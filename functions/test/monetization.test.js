"use strict";

const test = require("node:test");
const assert = require("node:assert/strict");
const crypto = require("node:crypto");
const Module = require("node:module");
const {
  hashPurchaseToken,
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

/**
 * Optimistic Concurrency Control (OCC) transactional Firestore mock.
 * - Exposes only `.doc()` (not `.document()`) to enforce `@google-cloud/firestore` compatibility.
 * - Enforces Firestore's read-before-write rule inside `runTransaction`.
 * - Tracks per-document versions across concurrent transactions and retries on conflict.
 */
function createOccFirestoreMock(initialDocs = {}) {
  const docs = new Map();
  for (const [docPath, data] of Object.entries(initialDocs)) {
    docs.set(docPath, { data: structuredClone(data), version: 1 });
  }

  const yieldTick = () => new Promise((resolve) => setImmediate(resolve));

  function makeDocRef(docPath) {
    return {
      path: docPath,
      collection(subCollection) {
        return makeCollectionRef(`${docPath}/${subCollection}`);
      },
      async get() {
        await yieldTick();
        const entry = docs.get(docPath);
        return {
          exists: Boolean(entry),
          data: () => (entry ? structuredClone(entry.data) : undefined),
        };
      },
    };
  }

  function makeCollectionRef(collectionPath) {
    return {
      doc(docId) {
        return makeDocRef(`${collectionPath}/${docId}`);
      },
    };
  }

  return {
    collection(collectionPath) {
      return makeCollectionRef(collectionPath);
    },
    getDocData(docPath) {
      const entry = docs.get(docPath);
      return entry ? structuredClone(entry.data) : null;
    },
    setDocData(docPath, data) {
      const prev = docs.get(docPath);
      docs.set(docPath, { data: structuredClone(data), version: (prev ? prev.version : 0) + 1 });
    },
    deleteDoc(docPath) {
      docs.delete(docPath);
    },
    async runTransaction(updateFn) {
      const maxAttempts = 10;
      for (let attempt = 0; attempt < maxAttempts; attempt += 1) {
        const readVersions = new Map();
        const pendingWrites = [];
        let hasWritten = false;

        const tx = {
          async get(ref) {
            if (hasWritten) {
              throw new Error("Firestore transactions require all reads to be executed before all writes.");
            }
            await yieldTick();
            const entry = docs.get(ref.path);
            readVersions.set(ref.path, entry ? entry.version : 0);
            return {
              exists: Boolean(entry),
              data: () => (entry ? structuredClone(entry.data) : undefined),
            };
          },
          set(ref, data, options) {
            hasWritten = true;
            pendingWrites.push({
              path: ref.path,
              data: structuredClone(data),
              merge: Boolean(options && options.merge),
            });
          },
        };

        const result = await updateFn(tx);
        await yieldTick();

        let conflict = false;
        for (const [docPath, expectedVersion] of readVersions.entries()) {
          const current = docs.get(docPath);
          const currentVersion = current ? current.version : 0;
          if (currentVersion !== expectedVersion) {
            conflict = true;
            break;
          }
        }
        if (conflict) {
          continue;
        }

        for (const write of pendingWrites) {
          const current = docs.get(write.path);
          const nextData =
            write.merge && current ? { ...structuredClone(current.data), ...write.data } : write.data;
          docs.set(write.path, {
            data: nextData,
            version: (current ? current.version : 0) + 1,
          });
        }
        return result;
      }
      throw new Error("OCC transaction failed after maximum retry attempts.");
    },
  };
}

function loadCloudFunctionsWithMocks({ db, playProductGet, playProductAck, verifierKeys = [] }) {
  const indexPath = require.resolve("../index.js");
  delete require.cache[indexPath];

  const originalLoad = Module._load;
  const originalFetch = global.fetch;

  class MockHttpsError extends Error {
    constructor(code, message) {
      super(message);
      this.code = code;
    }
  }

  Module._load = function patchedLoad(request, parent, isMain) {
    if (request === "firebase-admin") {
      return {
        initializeApp() {},
        firestore() {
          return db;
        },
      };
    }
    if (request === "firebase-functions/v2/https") {
      return {
        onCall(_opts, handler) {
          return handler;
        },
        onRequest(handler) {
          return handler;
        },
        HttpsError: MockHttpsError,
      };
    }
    if (request === "firebase-functions/v2/pubsub") {
      return {
        onMessagePublished(_topic, handler) {
          return handler;
        },
      };
    }
    if (request === "firebase-functions/params") {
      return {
        defineSecret() {
          return {
            value() {
              return JSON.stringify({ client_email: "test@example.com", private_key: "test-key" });
            },
          };
        },
      };
    }
    if (request === "googleapis") {
      return {
        google: {
          auth: {
            GoogleAuth: class GoogleAuth {},
          },
          androidpublisher() {
            return {
              purchases: {
                products: {
                  async get(params) {
                    const data = playProductGet
                      ? await playProductGet(params)
                      : { purchaseState: 0, acknowledgementState: 1, orderId: "GPA.CONCURRENT-1" };
                    return { data };
                  },
                  async acknowledge(params) {
                    if (playProductAck) {
                      await playProductAck(params);
                    }
                  },
                },
              },
            };
          },
        },
      };
    }
    return originalLoad.call(this, request, parent, isMain);
  };

  global.fetch = async () => ({
    async json() {
      return { keys: verifierKeys };
    },
  });

  let cloudFunctions;
  try {
    cloudFunctions = require(indexPath);
  } finally {
    Module._load = originalLoad;
  }

  return {
    cloudFunctions,
    cleanup() {
      global.fetch = originalFetch;
      delete require.cache[indexPath];
    },
  };
}

function createMockSsvHttpCall(rawQueryString, query) {
  const response = { statusCode: null, body: null };
  const req = {
    originalUrl: `/admobSsvCallback?${rawQueryString}`,
    query,
  };
  const res = {
    status(code) {
      response.statusCode = code;
      return {
        json(payload) {
          response.body = payload;
        },
      };
    },
  };
  return { req, res, response };
}

test("concurrent verifyPlayPurchase calls with one purchase token credit Atom Cores exactly once", async (t) => {
  const db = createOccFirestoreMock();
  const { cloudFunctions, cleanup } = loadCloudFunctionsWithMocks({
    db,
    playProductGet: async () => {
      await new Promise((resolve) => setImmediate(resolve));
      return { purchaseState: 0, acknowledgementState: 1, orderId: "GPA.RACE-1000" };
    },
  });
  t.after(cleanup);

  const purchaseReq = {
    auth: { uid: "pilot-race-purchase" },
    data: {
      productId: "atom_cores_1000",
      purchaseToken: "tok_concurrent_1000",
      packageName: "com.aistudio.atomstrike.xrqvkn",
      orderId: "GPA.RACE-1000",
    },
  };

  const [p1, p2] = await Promise.all([
    cloudFunctions.verifyPlayPurchase(purchaseReq),
    cloudFunctions.verifyPlayPurchase(purchaseReq),
  ]);

  const codes = [p1.code, p2.code].sort();
  assert.deepEqual(codes, ["DUPLICATE_TOKEN", "VERIFIED"]);
  assert.equal([p1.verified, p2.verified].filter(Boolean).length, 1);
  assert.equal(db.getDocData("users/pilot-race-purchase/monetization/wallet").atomCores, 1000);
});

test("concurrent admobSsvCallback calls with one signed transaction_id credit Atom Cores exactly once", async (t) => {
  const db = createOccFirestoreMock();
  const { publicKey, privateKey } = crypto.generateKeyPairSync("ec", { namedCurve: "prime256v1" });
  const publicKeyPem = publicKey.export({ type: "spki", format: "pem" });

  const { cloudFunctions, cleanup } = loadCloudFunctionsWithMocks({
    db,
    verifierKeys: [{ keyId: 101, pem: publicKeyPem }],
  });
  t.after(cleanup);

  const customData = JSON.stringify({
    placement: "double_debrief_cores",
    runId: "run_concurrent_ssv",
    baseDebriefCores: 180,
  });
  const baseQuery = `ad_network=5450213213286189855&ad_unit=12345&custom_data=${encodeURIComponent(
    customData
  )}&reward_amount=1&reward_item=cores&timestamp=1700000000&transaction_id=tx_ssv_race_1&user_id=pilot-race-ssv`;

  const signer = crypto.createSign("SHA256");
  signer.update(baseQuery);
  signer.end();
  const sig = signer.sign(privateKey).toString("base64").replace(/\+/g, "-").replace(/\//g, "_");
  const rawQueryString = `${baseQuery}&signature=${sig}&key_id=101`;
  const queryObj = {
    signature: sig,
    key_id: "101",
    transaction_id: "tx_ssv_race_1",
    user_id: "pilot-race-ssv",
    custom_data: customData,
  };

  const ssvA = createMockSsvHttpCall(rawQueryString, queryObj);
  const ssvB = createMockSsvHttpCall(rawQueryString, queryObj);

  await Promise.all([
    cloudFunctions.admobSsvCallback(ssvA.req, ssvA.res),
    cloudFunctions.admobSsvCallback(ssvB.req, ssvB.res),
  ]);

  assert.equal(ssvA.response.statusCode, 200);
  assert.equal(ssvB.response.statusCode, 200);
  const codes = [ssvA.response.body.code, ssvB.response.body.code].sort();
  assert.deepEqual(codes, ["DUPLICATE_TRANSACTION", "REWARD_GRANTED"]);
  assert.equal(db.getDocData("users/pilot-race-ssv/monetization/wallet").atomCores, 180);
});

test("concurrent handlePlayRtdn deliveries for one refunded token deduct Atom Cores exactly once", async (t) => {
  const token = "tok_concurrent_refund";
  const tokenHash = hashPurchaseToken(token);
  const uid = "pilot-race-refund";

  const db = createOccFirestoreMock({
    [`play_receipts/${tokenHash}`]: {
      uid,
      productId: "atom_cores_1000",
      orderId: "GPA.REFUND-RACE",
      status: "VERIFIED",
      verifiedAtMs: 1700000000000,
    },
    [`users/${uid}/purchases/${tokenHash}`]: {
      uid,
      productId: "atom_cores_1000",
      orderId: "GPA.REFUND-RACE",
      status: "VERIFIED",
      verifiedAtMs: 1700000000000,
    },
    [`users/${uid}/monetization/wallet`]: {
      atomCores: 2500,
      bonusDraftRerolls: 0,
    },
    [`users/${uid}/monetization/entitlements`]: {
      removeAdsOwned: false,
      ownedSkins: [],
    },
  });

  const { cloudFunctions, cleanup } = loadCloudFunctionsWithMocks({ db });
  t.after(cleanup);

  const messageDataBase64 = Buffer.from(
    JSON.stringify({
      packageName: "com.aistudio.atomstrike.xrqvkn",
      voidedPurchaseNotification: {
        purchaseToken: token,
        orderId: "GPA.REFUND-RACE",
      },
    }),
    "utf8"
  ).toString("base64");

  const rtdnEvent = { data: { message: { data: messageDataBase64 } } };

  const [r1, r2] = await Promise.all([
    cloudFunctions.handlePlayRtdn(rtdnEvent),
    cloudFunctions.handlePlayRtdn(rtdnEvent),
  ]);

  const actions = [r1.action, r2.action].sort();
  assert.deepEqual(actions, ["ALREADY_REFUNDED", "REVOKED"]);
  assert.equal(db.getDocData(`users/${uid}/monetization/wallet`).atomCores, 1500);
  assert.equal(db.getDocData(`play_receipts/${tokenHash}`).status, "REFUNDED");
});

test("in-flight verifyPlayPurchase cannot overwrite a REFUNDED receipt back to VERIFIED", async (t) => {
  const token = "tok_refund_races_verify";
  const tokenHash = hashPurchaseToken(token);
  const uid = "pilot-refund-vs-verify";

  const db = createOccFirestoreMock();
  const { cloudFunctions, cleanup } = loadCloudFunctionsWithMocks({
    db,
    playProductGet: async () => {
      // Simulate a refund committing while the Play Developer API call is in flight
      db.setDocData(`play_receipts/${tokenHash}`, {
        uid,
        productId: "atom_cores_1000",
        orderId: "GPA.RACE-VOID",
        status: "REFUNDED",
        refundedAtMs: 1700000001000,
      });
      return { purchaseState: 0, acknowledgementState: 1, orderId: "GPA.RACE-VOID" };
    },
  });
  t.after(cleanup);

  const res = await cloudFunctions.verifyPlayPurchase({
    auth: { uid },
    data: {
      productId: "atom_cores_1000",
      purchaseToken: token,
      packageName: "com.aistudio.atomstrike.xrqvkn",
      orderId: "GPA.RACE-VOID",
    },
  });

  assert.equal(res.verified, false);
  assert.equal(res.code, "REFUNDED_TOKEN");
  assert.equal(db.getDocData(`play_receipts/${tokenHash}`).status, "REFUNDED");
  assert.equal(db.getDocData(`users/${uid}/monetization/wallet`), null);
});

test("revokeRefundedPurchase returns UNKNOWN_RECEIPT if receipt disappears before transaction runs", async (t) => {
  const token = "tok_disappearing_receipt";
  const tokenHash = hashPurchaseToken(token);
  const uid = "pilot-missing-receipt";

  const db = createOccFirestoreMock({
    [`play_receipts/${tokenHash}`]: {
      uid,
      productId: "atom_cores_1000",
      orderId: "GPA.GONE",
      status: "VERIFIED",
    },
    [`users/${uid}/monetization/wallet`]: {
      atomCores: 2000,
      bonusDraftRerolls: 0,
    },
  });

  const originalRunTx = db.runTransaction.bind(db);
  db.runTransaction = async (updateFn) => {
    db.deleteDoc(`play_receipts/${tokenHash}`);
    return originalRunTx(updateFn);
  };

  const { cloudFunctions, cleanup } = loadCloudFunctionsWithMocks({ db });
  t.after(cleanup);

  const messageDataBase64 = Buffer.from(
    JSON.stringify({
      packageName: "com.aistudio.atomstrike.xrqvkn",
      voidedPurchaseNotification: {
        purchaseToken: token,
        orderId: "GPA.GONE",
      },
    }),
    "utf8"
  ).toString("base64");

  const res = await cloudFunctions.handlePlayRtdn({ data: { message: { data: messageDataBase64 } } });
  assert.equal(res.handled, true);
  assert.equal(res.action, "UNKNOWN_RECEIPT");
  assert.equal(db.getDocData(`users/${uid}/monetization/wallet`).atomCores, 2000);
});
