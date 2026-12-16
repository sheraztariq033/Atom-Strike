"use strict";

const test = require("node:test");
const assert = require("node:assert/strict");
const crypto = require("node:crypto");
const Module = require("node:module");
const {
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

function createMockFirestoreDb() {
  const docs = new Map();

  function makeDocRef(path) {
    return {
      path,
      collection(name) {
        return makeCollectionRef(`${path}/${name}`);
      },
      async get() {
        const exists = docs.has(path);
        return {
          exists,
          data: () => (exists ? { ...docs.get(path) } : undefined),
        };
      },
    };
  }

  function makeCollectionRef(path) {
    return {
      doc(id) {
        return makeDocRef(`${path}/${id}`);
      },
      document(id) {
        return makeDocRef(`${path}/${id}`);
      },
    };
  }

  return {
    collection(name) {
      return makeCollectionRef(name);
    },
    async runTransaction(fn) {
      const tx = {
        async get(ref) {
          return ref.get();
        },
        set(ref, data, options) {
          const prev = options && options.merge && docs.has(ref.path) ? docs.get(ref.path) : {};
          docs.set(ref.path, { ...prev, ...data });
        },
      };
      return fn(tx);
    },
    getDocData(path) {
      return docs.get(path) || null;
    },
  };
}

function loadFreshFunctionsIndex(mockDb = createMockFirestoreDb()) {
  const indexPath = require.resolve("../index");
  delete require.cache[indexPath];

  const originalLoad = Module._load;
  Module._load = function patchedLoad(request, parent, isMain) {
    if (request === "firebase-functions/v2/https") {
      return {
        onCall: (_opts, handler) => (typeof _opts === "function" ? _opts : handler),
        onRequest: (handler) => handler,
        HttpsError: class HttpsError extends Error {
          constructor(code, message) {
            super(message);
            this.code = code;
          }
        },
      };
    }
    if (request === "firebase-functions/v2/pubsub") {
      return {
        onMessagePublished: (_topic, handler) => handler,
      };
    }
    if (request === "firebase-functions/params") {
      return {
        defineSecret: (name) => ({ name, value: () => "{}" }),
      };
    }
    if (request === "firebase-admin") {
      return {
        initializeApp: () => {},
        firestore: () => mockDb,
      };
    }
    if (request === "googleapis") {
      return {
        google: {
          auth: { GoogleAuth: class GoogleAuth {} },
          androidpublisher: () => ({}),
        },
      };
    }
    return originalLoad.call(this, request, parent, isMain);
  };

  try {
    return require("../index");
  } finally {
    Module._load = originalLoad;
  }
}

function createSignedSsvRequest({
  privateKey,
  keyId = "101",
  txId = "tx_http_1",
  userId = "pilot-http-1",
  baseDebriefCores = 120,
}) {
  const customData = JSON.stringify({
    placement: "double_debrief_cores",
    runId: "run_http",
    baseDebriefCores,
  });
  const baseQuery = `ad_network=5450213213286189855&ad_unit=12345&custom_data=${encodeURIComponent(
    customData
  )}&reward_amount=1&reward_item=cores&timestamp=1700000000&transaction_id=${txId}&user_id=${userId}`;
  const signer = crypto.createSign("SHA256");
  signer.update(baseQuery);
  signer.end();
  const signature = signer.sign(privateKey).toString("base64").replace(/\+/g, "-").replace(/\//g, "_");
  const rawQueryString = `${baseQuery}&signature=${signature}&key_id=${keyId}`;

  return {
    method: "GET",
    originalUrl: `/admobSsvCallback?${rawQueryString}`,
    query: {
      signature,
      key_id: keyId,
      transaction_id: txId,
      user_id: userId,
      custom_data: customData,
    },
  };
}

function createMockResponse() {
  return {
    statusCode: 200,
    headers: {},
    body: null,
    set(name, value) {
      this.headers[name] = value;
      return this;
    },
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

test("admobSsvCallback rejects non-GET and missing query params with zero fetch calls", async () => {
  const { admobSsvCallback } = loadFreshFunctionsIndex();
  const originalFetch = global.fetch;
  const fetchCalls = [];
  global.fetch = async (url, options) => {
    fetchCalls.push({ url, options });
    throw new Error("fetch should not be called");
  };

  try {
    const postRes = createMockResponse();
    await admobSsvCallback({ method: "POST", originalUrl: "/admobSsvCallback", query: {} }, postRes);
    assert.equal(postRes.statusCode, 405);
    assert.equal(postRes.headers.Allow, "GET");
    assert.equal(postRes.body.verified, false);
    assert.equal(postRes.body.code, "METHOD_NOT_ALLOWED");

    const emptyGetRes1 = createMockResponse();
    await admobSsvCallback({ method: "GET", originalUrl: "/admobSsvCallback", query: {} }, emptyGetRes1);
    assert.equal(emptyGetRes1.statusCode, 400);
    assert.equal(emptyGetRes1.body.verified, false);
    assert.equal(emptyGetRes1.body.code, "MISSING_PARAMETERS");

    const emptyGetRes2 = createMockResponse();
    await admobSsvCallback(
      {
        method: "GET",
        originalUrl: "/admobSsvCallback?key_id=101",
        query: { key_id: "101", signature: "   ", transaction_id: ["tx1"], user_id: "pilot-1" },
      },
      emptyGetRes2
    );
    assert.equal(emptyGetRes2.statusCode, 400);
    assert.equal(emptyGetRes2.body.verified, false);
    assert.equal(emptyGetRes2.body.code, "MISSING_PARAMETERS");

    assert.equal(fetchCalls.length, 0);
  } finally {
    global.fetch = originalFetch;
  }
});

test("admobSsvCallback caches verifier keys with timeout signal and handles key rotation with cooldown", async () => {
  const mockDb = createMockFirestoreDb();
  const { admobSsvCallback } = loadFreshFunctionsIndex(mockDb);
  const keyPair1 = crypto.generateKeyPairSync("ec", { namedCurve: "prime256v1" });
  const keyPair2 = crypto.generateKeyPairSync("ec", { namedCurve: "prime256v1" });
  const pem1 = keyPair1.publicKey.export({ type: "spki", format: "pem" });
  const pem2 = keyPair2.publicKey.export({ type: "spki", format: "pem" });

  const originalFetch = global.fetch;
  const originalDateNow = Date.now;
  let fakeNow = 1_700_000_000_000;
  Date.now = () => fakeNow;

  let currentKeys = [{ keyId: 101, pem: pem1 }];
  const fetchCalls = [];
  global.fetch = async (url, options) => {
    fetchCalls.push({ url, options });
    return {
      ok: true,
      status: 200,
      async json() {
        return { keys: currentKeys };
      },
    };
  };

  try {
    // First valid request populates cache and passes AbortSignal timeout
    const req1 = createSignedSsvRequest({ privateKey: keyPair1.privateKey, keyId: "101", txId: "tx_cache_1" });
    const res1 = createMockResponse();
    await admobSsvCallback(req1, res1);
    assert.equal(res1.statusCode, 200);
    assert.equal(res1.body.verified, true);
    assert.equal(res1.body.code, "REWARD_GRANTED");
    assert.equal(fetchCalls.length, 1);
    assert.ok(fetchCalls[0].options && fetchCalls[0].options.signal instanceof AbortSignal);

    // Second valid request reuses cached keys without fetching again
    const req2 = createSignedSsvRequest({ privateKey: keyPair1.privateKey, keyId: "101", txId: "tx_cache_2" });
    const res2 = createMockResponse();
    await admobSsvCallback(req2, res2);
    assert.equal(res2.statusCode, 200);
    assert.equal(res2.body.verified, true);
    assert.equal(fetchCalls.length, 1);

    // Rotated key triggers one cache-miss refresh and succeeds
    currentKeys = [
      { keyId: 101, pem: pem1 },
      { keyId: 202, pem: pem2 },
    ];
    const req3 = createSignedSsvRequest({ privateKey: keyPair2.privateKey, keyId: "202", txId: "tx_cache_3" });
    const res3 = createMockResponse();
    await admobSsvCallback(req3, res3);
    assert.equal(res3.statusCode, 200);
    assert.equal(res3.body.verified, true);
    assert.equal(fetchCalls.length, 2);

    // Unknown key within cooldown window does not trigger another fetch
    const req4 = createSignedSsvRequest({ privateKey: keyPair2.privateKey, keyId: "999", txId: "tx_cache_4" });
    const res4 = createMockResponse();
    await admobSsvCallback(req4, res4);
    assert.equal(res4.statusCode, 400);
    assert.equal(res4.body.code, "UNKNOWN_KEY_ID");
    assert.equal(fetchCalls.length, 2);

    // After 24h TTL expires, next valid request refreshes keys
    fakeNow += 24 * 60 * 60 * 1000 + 1;
    const req5 = createSignedSsvRequest({ privateKey: keyPair2.privateKey, keyId: "202", txId: "tx_cache_5" });
    const res5 = createMockResponse();
    await admobSsvCallback(req5, res5);
    assert.equal(res5.statusCode, 200);
    assert.equal(fetchCalls.length, 3);
  } finally {
    global.fetch = originalFetch;
    Date.now = originalDateNow;
  }
});

test("admobSsvCallback preserves valid cached keys when refresh returns non-2xx or malformed response", async () => {
  const mockDb = createMockFirestoreDb();
  const { admobSsvCallback } = loadFreshFunctionsIndex(mockDb);
  const { publicKey, privateKey } = crypto.generateKeyPairSync("ec", { namedCurve: "prime256v1" });
  const pem = publicKey.export({ type: "spki", format: "pem" });

  const originalFetch = global.fetch;
  const originalConsoleError = console.error;
  const originalDateNow = Date.now;
  let fakeNow = 1_700_000_000_000;
  Date.now = () => fakeNow;
  console.error = () => {};

  let fetchCount = 0;
  global.fetch = async () => {
    fetchCount += 1;
    if (fetchCount === 1) {
      return { ok: true, status: 200, async json() { return { keys: [{ keyId: 101, pem }] }; } };
    }
    if (fetchCount === 2) {
      return { ok: false, status: 503, async json() { return {}; } };
    }
    return { ok: true, status: 200, async json() { return { unexpected: true }; } };
  };

  try {
    // Warm the cache with key 101
    const res1 = createMockResponse();
    await admobSsvCallback(createSignedSsvRequest({ privateKey, keyId: "101", txId: "tx_keep_1" }), res1);
    assert.equal(res1.statusCode, 200);
    assert.equal(fetchCount, 1);

    // Unknown key triggers refresh that gets HTTP 503 -> safe 500, cache stays intact
    const res2 = createMockResponse();
    await admobSsvCallback(createSignedSsvRequest({ privateKey, keyId: "777", txId: "tx_keep_2" }), res2);
    assert.equal(res2.statusCode, 500);
    assert.equal(res2.body.code, "INTERNAL_ERROR");
    assert.equal(fetchCount, 2);

    // Existing cached key 101 still works without fetching
    const res3 = createMockResponse();
    await admobSsvCallback(createSignedSsvRequest({ privateKey, keyId: "101", txId: "tx_keep_3" }), res3);
    assert.equal(res3.statusCode, 200);
    assert.equal(fetchCount, 2);

    // After cooldown, malformed JSON response also returns safe 500 without clobbering cache
    fakeNow += 61 * 1000;
    const res4 = createMockResponse();
    await admobSsvCallback(createSignedSsvRequest({ privateKey, keyId: "888", txId: "tx_keep_4" }), res4);
    assert.equal(res4.statusCode, 500);
    assert.equal(res4.body.code, "INTERNAL_ERROR");
    assert.equal(fetchCount, 3);

    const res5 = createMockResponse();
    await admobSsvCallback(createSignedSsvRequest({ privateKey, keyId: "101", txId: "tx_keep_5" }), res5);
    assert.equal(res5.statusCode, 200);
    assert.equal(fetchCount, 3);
  } finally {
    global.fetch = originalFetch;
    console.error = originalConsoleError;
    Date.now = originalDateNow;
  }
});

test("admobSsvCallback sanitizes HTTP 500 errors and logs details server-side", async () => {
  const { admobSsvCallback } = loadFreshFunctionsIndex();
  const { privateKey } = crypto.generateKeyPairSync("ec", { namedCurve: "prime256v1" });
  const canary = "INTERNAL_CANARY_ERR_BACKEND_DETAIL_9481";

  const originalFetch = global.fetch;
  const originalConsoleError = console.error;
  const loggedErrors = [];
  console.error = (...args) => {
    loggedErrors.push(args);
  };
  global.fetch = async () => {
    throw new Error(canary);
  };

  try {
    const req = createSignedSsvRequest({ privateKey, keyId: "101", txId: "tx_err_1" });
    const res = createMockResponse();
    await admobSsvCallback(req, res);

    assert.equal(res.statusCode, 500);
    assert.deepEqual(res.body, {
      verified: false,
      code: "INTERNAL_ERROR",
      reason: "Internal server error.",
    });
    assert.equal(JSON.stringify(res.body).includes(canary), false);
    assert.equal(loggedErrors.length, 1);
    assert.equal(loggedErrors[0][1].message, canary);
  } finally {
    global.fetch = originalFetch;
    console.error = originalConsoleError;
  }
});
