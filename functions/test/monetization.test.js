"use strict";

const test = require("node:test");
const assert = require("node:assert/strict");
const crypto = require("node:crypto");
const Module = require("node:module");
const {
  isValidFirestoreDocId,
  normalizeSsvQuery,
  verifyPlayPurchase,
  handlePlayRtdnNotification,
  handleAdmobSsvCallback,
  spendAtomCoresForSkin,
} = require("../src/monetizationService");

/**
 * In-memory Firestore emulator stub implementing the exact transactional
 * contract used by Cloud Functions.
 */
function createInMemoryFirestoreEmulator() {
  const receipts = new Map();
  const wallets = new Map();
  const entitlements = new Map();
  const adRewards = new Map();

  return {
    getWallet(uid) {
      return wallets.get(uid) || { atomCores: 0, bonusDraftRerolls: 0 };
    },
    getEntitlements(uid) {
      return entitlements.get(uid) || { removeAdsOwned: false, ownedSkins: [] };
    },
    async getPurchaseReceipt(tokenHash) {
      return receipts.get(tokenHash) || null;
    },
    async applyVerifiedPurchase({ uid, tokenHash, productId, orderId, sku, nowMs }) {
      const wallet = this.getWallet(uid);
      const ent = this.getEntitlements(uid);
      const nextWallet = {
        atomCores: wallet.atomCores + sku.atomCores,
        bonusDraftRerolls: wallet.bonusDraftRerolls + sku.bonusDraftRerolls,
        updatedAtMs: nowMs,
      };
      const skins = new Set(ent.ownedSkins);
      if (sku.skinId) skins.add(sku.skinId);
      const nextEnt = {
        removeAdsOwned: ent.removeAdsOwned || sku.removeAds,
        ownedSkins: Array.from(skins).sort(),
        updatedAtMs: nowMs,
      };
      receipts.set(tokenHash, { uid, productId, orderId, status: "VERIFIED", verifiedAtMs: nowMs });
      wallets.set(uid, nextWallet);
      entitlements.set(uid, nextEnt);
      return { wallet: nextWallet, entitlements: nextEnt };
    },
    async revokeRefundedPurchase({ uid, tokenHash, sku, nowMs }) {
      const existing = receipts.get(tokenHash);
      const wallet = this.getWallet(uid);
      const ent = this.getEntitlements(uid);
      const nextWallet = {
        atomCores: Math.max(0, wallet.atomCores - (sku ? sku.atomCores : 0)),
        bonusDraftRerolls: Math.max(0, wallet.bonusDraftRerolls - (sku ? sku.bonusDraftRerolls : 0)),
        updatedAtMs: nowMs,
      };
      const skins = new Set(ent.ownedSkins);
      if (sku && sku.skinId) skins.delete(sku.skinId);
      const nextEnt = {
        removeAdsOwned: sku && sku.removeAds ? false : ent.removeAdsOwned,
        ownedSkins: Array.from(skins).sort(),
        updatedAtMs: nowMs,
      };
      receipts.set(tokenHash, { ...existing, status: "REFUNDED", refundedAtMs: nowMs });
      wallets.set(uid, nextWallet);
      entitlements.set(uid, nextEnt);
      return { wallet: nextWallet, entitlements: nextEnt };
    },
    async hasAdRewardTransaction(uid, txId) {
      return adRewards.has(`${uid}:${txId}`);
    },
    async recordVerifiedAdReward({ uid, txId, placement, runId, coresToGrant, nowMs }) {
      const wallet = this.getWallet(uid);
      const nextWallet = {
        ...wallet,
        atomCores: wallet.atomCores + coresToGrant,
        updatedAtMs: nowMs,
      };
      adRewards.set(`${uid}:${txId}`, { placement, runId, coresToGrant, verifiedAtMs: nowMs });
      wallets.set(uid, nextWallet);
      return { wallet: nextWallet };
    },
    async spendCoresForSkin({ uid, skinId, cost, nowMs }) {
      const wallet = this.getWallet(uid);
      const ent = this.getEntitlements(uid);
      const skins = new Set(ent.ownedSkins);
      if (skins.has(skinId)) {
        return { verified: false, code: "ALREADY_OWNED", reason: "Skin already owned." };
      }
      if (wallet.atomCores < cost) {
        return { verified: false, code: "INSUFFICIENT_CORES", reason: "Insufficient Atom Cores." };
      }
      skins.add(skinId);
      const nextWallet = { ...wallet, atomCores: wallet.atomCores - cost, updatedAtMs: nowMs };
      const nextEnt = { ...ent, ownedSkins: Array.from(skins).sort(), updatedAtMs: nowMs };
      wallets.set(uid, nextWallet);
      entitlements.set(uid, nextEnt);
      return { verified: true, code: "UNLOCKED", wallet: nextWallet, entitlements: nextEnt };
    },
  };
}

test("verifyPlayPurchase validates valid token, acknowledges server-side, and grants entitlements", async () => {
  const store = createInMemoryFirestoreEmulator();
  let acknowledgedCount = 0;
  const playApi = {
    async getProductPurchase() {
      return { purchaseState: 0, acknowledgementState: 0, orderId: "GPA.1111-2222-3333" };
    },
    async acknowledgeProductPurchase() {
      acknowledgedCount += 1;
    },
  };

  const res = await verifyPlayPurchase({
    uid: "pilot-001",
    packageName: "com.aistudio.atomstrike.xrqvkn",
    productId: "atom_vanguard_commander_bundle",
    purchaseToken: "tok_valid_vanguard_001",
    orderId: "GPA.1111-2222-3333",
    store,
    playApi,
  });

  assert.equal(res.verified, true);
  assert.equal(res.code, "VERIFIED");
  assert.equal(acknowledgedCount, 1);
  assert.equal(store.getWallet("pilot-001").atomCores, 4000);
  assert.equal(store.getEntitlements("pilot-001").removeAdsOwned, true);
  assert.deepEqual(store.getEntitlements("pilot-001").ownedSkins, ["ARCTIC_AEGIS"]);
});

test("verifyPlayPurchase rejects duplicate purchase token replay", async () => {
  const store = createInMemoryFirestoreEmulator();
  const playApi = {
    async getProductPurchase() {
      return { purchaseState: 0, acknowledgementState: 1, orderId: "GPA.DUP-001" };
    },
    async acknowledgeProductPurchase() {},
  };

  const first = await verifyPlayPurchase({
    uid: "pilot-002",
    packageName: "com.aistudio.atomstrike.xrqvkn",
    productId: "atom_cores_1000",
    purchaseToken: "tok_dup_1000",
    store,
    playApi,
  });
  assert.equal(first.verified, true);
  assert.equal(store.getWallet("pilot-002").atomCores, 1000);

  const second = await verifyPlayPurchase({
    uid: "pilot-002",
    packageName: "com.aistudio.atomstrike.xrqvkn",
    productId: "atom_cores_1000",
    purchaseToken: "tok_dup_1000",
    store,
    playApi,
  });
  assert.equal(second.verified, false);
  assert.equal(second.code, "DUPLICATE_TOKEN");
  assert.equal(store.getWallet("pilot-002").atomCores, 1000);
});

test("handlePlayRtdnNotification revokes refunded entitlements and blocks re-claim of refunded token", async () => {
  const store = createInMemoryFirestoreEmulator();
  const playApi = {
    async getProductPurchase() {
      return { purchaseState: 0, acknowledgementState: 0, orderId: "GPA.REF-001" };
    },
    async acknowledgeProductPurchase() {},
  };

  await verifyPlayPurchase({
    uid: "pilot-003",
    packageName: "com.aistudio.atomstrike.xrqvkn",
    productId: "atom_vanguard_commander_bundle",
    purchaseToken: "tok_refunded_bundle",
    store,
    playApi,
  });

  const rtdnPayload = Buffer.from(
    JSON.stringify({
      packageName: "com.aistudio.atomstrike.xrqvkn",
      voidedPurchaseNotification: {
        purchaseToken: "tok_refunded_bundle",
        orderId: "GPA.REF-001",
      },
    }),
    "utf8"
  ).toString("base64");

  const rtdnRes = await handlePlayRtdnNotification({ messageDataBase64: rtdnPayload, store });
  assert.equal(rtdnRes.handled, true);
  assert.equal(rtdnRes.action, "REVOKED");
  assert.equal(store.getWallet("pilot-003").atomCores, 0);
  assert.equal(store.getEntitlements("pilot-003").removeAdsOwned, false);
  assert.deepEqual(store.getEntitlements("pilot-003").ownedSkins, []);

  // Re-submitting the refunded token must be rejected
  const reclaimRes = await verifyPlayPurchase({
    uid: "pilot-003",
    packageName: "com.aistudio.atomstrike.xrqvkn",
    productId: "atom_vanguard_commander_bundle",
    purchaseToken: "tok_refunded_bundle",
    store,
    playApi,
  });
  assert.equal(reclaimRes.verified, false);
  assert.equal(reclaimRes.code, "REFUNDED_TOKEN");
});

test("handleAdmobSsvCallback verifies ECDSA signature, grants 2x debrief cores, and blocks replay", async () => {
  const store = createInMemoryFirestoreEmulator();
  const { publicKey, privateKey } = crypto.generateKeyPairSync("ec", { namedCurve: "prime256v1" });
  const publicKeyPem = publicKey.export({ type: "spki", format: "pem" });

  const customData = JSON.stringify({
    placement: "double_debrief_cores",
    runId: "run_42",
    baseDebriefCores: 180,
  });
  const baseQuery = `ad_network=5450213213286189855&ad_unit=12345&custom_data=${encodeURIComponent(
    customData
  )}&reward_amount=1&reward_item=cores&timestamp=1700000000&transaction_id=tx_ssv_99&user_id=pilot-004`;

  const signer = crypto.createSign("SHA256");
  signer.update(baseQuery);
  signer.end();
  const sig = signer.sign(privateKey).toString("base64").replace(/\+/g, "-").replace(/\//g, "_");
  const rawQueryString = `${baseQuery}&signature=${sig}&key_id=101`;

  const queryObj = {
    signature: sig,
    key_id: "101",
    transaction_id: "tx_ssv_99",
    user_id: "pilot-004",
    custom_data: customData,
  };

  const first = await handleAdmobSsvCallback({
    rawQueryString,
    query: queryObj,
    publicKeyPem,
    store,
  });
  assert.equal(first.verified, true);
  assert.equal(first.code, "REWARD_GRANTED");
  assert.equal(first.coresAwarded, 180);
  assert.equal(store.getWallet("pilot-004").atomCores, 180);

  // Replay with same transaction_id must not double-grant
  const replay = await handleAdmobSsvCallback({
    rawQueryString,
    query: queryObj,
    publicKeyPem,
    store,
  });
  assert.equal(replay.verified, true);
  assert.equal(replay.code, "DUPLICATE_TRANSACTION");
  assert.equal(store.getWallet("pilot-004").atomCores, 180);

  // Tampered query must fail signature check
  const tampered = await handleAdmobSsvCallback({
    rawQueryString: rawQueryString.replace("180", "9999"),
    query: queryObj,
    publicKeyPem,
    store,
  });
  assert.equal(tampered.verified, false);
  assert.equal(tampered.code, "INVALID_SIGNATURE");
});

test("spendAtomCoresForSkin deducts cores and grants skin entitlement atomically", async () => {
  const store = createInMemoryFirestoreEmulator();
  const playApi = {
    async getProductPurchase() {
      return { purchaseState: 0, acknowledgementState: 1 };
    },
    async acknowledgeProductPurchase() {},
  };

  await verifyPlayPurchase({
    uid: "pilot-005",
    packageName: "com.aistudio.atomstrike.xrqvkn",
    productId: "atom_cores_5750",
    purchaseToken: "tok_cores_5750",
    store,
    playApi,
  });

  const unlocked = await spendAtomCoresForSkin({
    uid: "pilot-005",
    skinId: "OBSIDIAN_STEALTH",
    store,
  });
  assert.equal(unlocked.verified, true);
  assert.equal(store.getWallet("pilot-005").atomCores, 5750 - 2400);
  assert.deepEqual(store.getEntitlements("pilot-005").ownedSkins, ["OBSIDIAN_STEALTH"]);
});

function createSignedAdmobSsvFixture({
  userId = "pilot-004",
  transactionId = "tx_ssv_99",
  keyId = "101",
  customDataObj = { placement: "double_debrief_cores", runId: "run_42", baseDebriefCores: 180 },
} = {}) {
  const { publicKey, privateKey } = crypto.generateKeyPairSync("ec", { namedCurve: "prime256v1" });
  const publicKeyPem = publicKey.export({ type: "spki", format: "pem" });
  const customData = JSON.stringify(customDataObj);
  const baseQuery = `ad_network=5450213213286189855&ad_unit=12345&custom_data=${encodeURIComponent(
    customData
  )}&reward_amount=1&reward_item=cores&timestamp=1700000000&transaction_id=${encodeURIComponent(
    String(transactionId)
  )}&user_id=${encodeURIComponent(String(userId))}`;

  const signer = crypto.createSign("SHA256");
  signer.update(baseQuery);
  signer.end();
  const signature = signer.sign(privateKey).toString("base64").replace(/\+/g, "-").replace(/\//g, "_");
  const rawQueryString = `${baseQuery}&signature=${signature}&key_id=${keyId}`;

  return {
    publicKeyPem,
    signature,
    rawQueryString,
    customData,
    query: {
      signature,
      key_id: keyId,
      transaction_id: transactionId,
      user_id: userId,
      custom_data: customData,
    },
  };
}

function createRecordingStore() {
  const calls = [];
  return {
    calls,
    async hasAdRewardTransaction(uid, txId) {
      calls.push({ method: "hasAdRewardTransaction", uid, txId });
      return false;
    },
    async recordVerifiedAdReward(payload) {
      calls.push({ method: "recordVerifiedAdReward", payload });
      return { wallet: { atomCores: 0, bonusDraftRerolls: 0 } };
    },
  };
}

test("isValidFirestoreDocId accepts valid UIDs and AdMob transaction IDs and rejects traversal or invalid inputs", () => {
  assert.equal(isValidFirestoreDocId("pilot-004"), true);
  assert.equal(isValidFirestoreDocId("FirebaseAuthUid1234567890AB"), true);
  assert.equal(isValidFirestoreDocId("tx_ssv_99"), true);
  assert.equal(isValidFirestoreDocId("tx.123:456-abc_def"), true);
  assert.equal(isValidFirestoreDocId("a".repeat(128)), true);

  const invalidValues = [
    "",
    "a".repeat(129),
    "pilot-test/nested_col/nested_doc",
    "tx1/subcol/doc1",
    "pilot\\nested",
    ".",
    "..",
    "foo..bar",
    "__reserved__",
    "__leading",
    "trailing__",
    "bad id with space",
    "bad\nid",
    "bad\x00id",
    ["pilot-004"],
    { id: "pilot-004" },
    12345,
    null,
    undefined,
  ];
  for (const val of invalidValues) {
    assert.equal(isValidFirestoreDocId(val), false, `Expected invalid doc ID: ${JSON.stringify(val)}`);
  }
});

test("normalizeSsvQuery accepts single-string query maps and rejects duplicate array or object values", () => {
  const ok = normalizeSsvQuery({ user_id: "pilot-004", transaction_id: "tx_1", key_id: "101", signature: "abc" });
  assert.equal(ok.valid, true);
  assert.deepEqual(ok.query, { user_id: "pilot-004", transaction_id: "tx_1", key_id: "101", signature: "abc" });

  assert.equal(normalizeSsvQuery({ user_id: ["pilot-1", "pilot-2"] }).valid, false);
  assert.equal(normalizeSsvQuery({ transaction_id: ["tx1", "tx2"] }).valid, false);
  assert.equal(normalizeSsvQuery({ signature: { raw: "abc" } }).valid, false);
  assert.equal(normalizeSsvQuery(null).valid, false);
  assert.equal(normalizeSsvQuery([]).valid, false);
});

test("handleAdmobSsvCallback rejects slash-delimited, traversal, oversized, and non-string IDs without touching store", async () => {
  const cases = [
    {
      name: "both slash-delimited user_id and transaction_id",
      userId: "pilot-test/nested_col/nested_doc",
      transactionId: "tx1/subcol/doc1",
    },
    {
      name: "slash-delimited user_id only",
      userId: "pilot-test/nested_col/nested_doc",
      transactionId: "tx_valid_1",
    },
    {
      name: "slash-delimited transaction_id only",
      userId: "pilot-valid-1",
      transactionId: "tx1/subcol/doc1",
    },
    {
      name: "dot-dot user_id",
      userId: "..",
      transactionId: "tx_valid_2",
    },
    {
      name: "dot-dot transaction_id",
      userId: "pilot-valid-2",
      transactionId: "..",
    },
    {
      name: "single-dot user_id",
      userId: ".",
      transactionId: "tx_valid_3",
    },
    {
      name: "reserved double-underscore transaction_id",
      userId: "pilot-valid-4",
      transactionId: "__reserved__",
    },
    {
      name: "oversized user_id (>128 chars)",
      userId: "u".repeat(129),
      transactionId: "tx_valid_5",
    },
  ];

  for (const tc of cases) {
    const fixture = createSignedAdmobSsvFixture({
      userId: tc.userId,
      transactionId: tc.transactionId,
    });
    const recordingStore = createRecordingStore();
    const res = await handleAdmobSsvCallback({
      rawQueryString: fixture.rawQueryString,
      query: fixture.query,
      publicKeyPem: fixture.publicKeyPem,
      store: recordingStore,
    });
    assert.equal(res.verified, false, `Expected verified=false for ${tc.name}`);
    assert.equal(res.code, "INVALID_PARAMETERS", `Expected INVALID_PARAMETERS for ${tc.name}`);
    assert.equal(recordingStore.calls.length, 0, `Expected 0 store calls for ${tc.name}`);
  }
});

test("handleAdmobSsvCallback rejects array and object query parameters without throwing or touching store", async () => {
  const fixture = createSignedAdmobSsvFixture();
  const invalidQueryOverrides = [
    { user_id: ["pilot-1", "pilot-2"] },
    { transaction_id: ["tx1", "tx2"] },
    { signature: [fixture.signature, fixture.signature] },
    { signature: { value: fixture.signature } },
    { key_id: ["101", "102"] },
    { key_id: { value: "101" } },
    { custom_data: [fixture.customData, fixture.customData] },
  ];

  for (const override of invalidQueryOverrides) {
    const recordingStore = createRecordingStore();
    const res = await handleAdmobSsvCallback({
      rawQueryString: fixture.rawQueryString,
      query: { ...fixture.query, ...override },
      publicKeyPem: fixture.publicKeyPem,
      store: recordingStore,
    });
    assert.equal(res.verified, false);
    assert.equal(res.code, "INVALID_PARAMETERS");
    assert.equal(recordingStore.calls.length, 0);
  }
});

test("handleAdmobSsvCallback still verifies valid AdMob transaction_id containing dots and colons", async () => {
  const store = createInMemoryFirestoreEmulator();
  const fixture = createSignedAdmobSsvFixture({
    userId: "pilot-006",
    transactionId: "admob.tx:2026-12-16_01",
  });
  const res = await handleAdmobSsvCallback({
    rawQueryString: fixture.rawQueryString,
    query: fixture.query,
    publicKeyPem: fixture.publicKeyPem,
    store,
  });
  assert.equal(res.verified, true);
  assert.equal(res.code, "REWARD_GRANTED");
  assert.equal(store.getWallet("pilot-006").atomCores, 180);
});

test("functions/index.js rejects duplicate array query params with HTTP 400 and enforces store-level ID validation", async () => {
  const indexPath = require.resolve("../index.js");
  delete require.cache[indexPath];

  const dbCalls = [];
  const fakeDb = {
    collection(name) {
      dbCalls.push({ method: "collection", name });
      throw new Error("Firestore collection should not be accessed for invalid IDs");
    },
    runTransaction() {
      dbCalls.push({ method: "runTransaction" });
      throw new Error("Firestore runTransaction should not be accessed for invalid IDs");
    },
  };

  let capturedStore = null;
  let fetchCalls = 0;
  const originalFetch = global.fetch;
  const originalLoad = Module._load;

  try {
    global.fetch = async () => {
      fetchCalls += 1;
      return {
        async json() {
          return { keys: [{ keyId: 101, pem: "FAKE_PEM" }] };
        },
      };
    };

    const realService = require("../src/monetizationService");
    Module._load = function (request, parent, isMain) {
      if (request === "firebase-functions/v2/https") {
        return {
          onCall: (_opts, fn) => fn,
          onRequest: (fn) => fn,
          HttpsError: class HttpsError extends Error {},
        };
      }
      if (request === "firebase-functions/v2/pubsub") {
        return { onMessagePublished: (_topic, fn) => fn };
      }
      if (request === "firebase-functions/params") {
        return { defineSecret: () => ({ value: () => "{}" }) };
      }
      if (request === "firebase-admin") {
        return {
          initializeApp: () => {},
          firestore: () => fakeDb,
        };
      }
      if (request === "googleapis") {
        return { google: { auth: { GoogleAuth: class {} }, androidpublisher: () => ({}) } };
      }
      if (request === "./src/monetizationService" && parent && parent.filename === indexPath) {
        return {
          ...realService,
          async handleAdmobSsvCallback(args) {
            capturedStore = args.store;
            return { verified: true, code: "REWARD_GRANTED" };
          },
        };
      }
      return originalLoad.call(this, request, parent, isMain);
    };

    const functionsIndex = require("../index.js");

    function createMockRes() {
      return {
        statusCode: null,
        body: null,
        status(code) {
          this.statusCode = code;
          return this;
        },
        json(payload) {
          this.body = payload;
          return this;
        },
      };
    }

    // 1. Duplicate query parameters parsed as arrays must be rejected with HTTP 400 before fetch or Firestore
    const dupRes = createMockRes();
    await functionsIndex.admobSsvCallback(
      {
        originalUrl: "/admobSsvCallback?user_id=pilot-1&user_id=pilot-2&transaction_id=tx1&key_id=101&signature=sig",
        query: {
          user_id: ["pilot-1", "pilot-2"],
          transaction_id: "tx1",
          key_id: "101",
          signature: "sig",
        },
      },
      dupRes
    );
    assert.equal(dupRes.statusCode, 400);
    assert.equal(dupRes.body.verified, false);
    assert.equal(dupRes.body.code, "INVALID_PARAMETERS");
    assert.equal(fetchCalls, 0);
    assert.equal(dbCalls.length, 0);

    // 2. Slash-delimited user_id must be rejected with HTTP 400 before fetch or Firestore
    const slashRes = createMockRes();
    await functionsIndex.admobSsvCallback(
      {
        originalUrl: "/admobSsvCallback?user_id=pilot/col/doc&transaction_id=tx1&key_id=101&signature=sig",
        query: {
          user_id: "pilot/col/doc",
          transaction_id: "tx1",
          key_id: "101",
          signature: "sig",
        },
      },
      slashRes
    );
    assert.equal(slashRes.statusCode, 400);
    assert.equal(slashRes.body.verified, false);
    assert.equal(slashRes.body.code, "INVALID_PARAMETERS");
    assert.equal(fetchCalls, 0);
    assert.equal(dbCalls.length, 0);

    // 3. Valid request reaches handleAdmobSsvCallback with createFirestoreStore()
    const validRes = createMockRes();
    await functionsIndex.admobSsvCallback(
      {
        originalUrl: "/admobSsvCallback?user_id=pilot-004&transaction_id=tx_1&signature=sig&key_id=101",
        query: {
          user_id: "pilot-004",
          transaction_id: "tx_1",
          key_id: "101",
          signature: "sig",
        },
      },
      validRes
    );
    assert.equal(validRes.statusCode, 200);
    assert.equal(fetchCalls, 1);
    assert.ok(capturedStore, "Expected createFirestoreStore() instance to be passed to handleAdmobSsvCallback");

    // 4. Defensive store-level checks reject invalid uid/txId even if called directly
    await assert.rejects(
      () => capturedStore.hasAdRewardTransaction("pilot-test/nested_col/nested_doc", "tx1"),
      /Invalid Firestore document ID for uid/
    );
    await assert.rejects(
      () => capturedStore.hasAdRewardTransaction("pilot-test", "tx1/subcol/doc1"),
      /Invalid Firestore document ID for txId/
    );
    await assert.rejects(
      () =>
        capturedStore.recordVerifiedAdReward({
          uid: "..",
          txId: "tx1",
          placement: "double_debrief_cores",
          runId: "run_1",
          coresToGrant: 100,
          nowMs: 1,
        }),
      /Invalid Firestore document ID for uid/
    );
    await assert.rejects(
      () =>
        capturedStore.recordVerifiedAdReward({
          uid: "pilot-test",
          txId: ["tx1", "tx2"],
          placement: "double_debrief_cores",
          runId: "run_1",
          coresToGrant: 100,
          nowMs: 1,
        }),
      /Invalid Firestore document ID for txId/
    );
    assert.equal(dbCalls.length, 0, "Firestore should never be called when store-level ID validation fails");
  } finally {
    Module._load = originalLoad;
    global.fetch = originalFetch;
    delete require.cache[indexPath];
  }
});
