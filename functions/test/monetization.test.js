"use strict";

const test = require("node:test");
const assert = require("node:assert/strict");
const crypto = require("node:crypto");
const {
  extractRawQueryString,
  parseAdmobSsvQuery,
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

function createSignedAdmobSsvFixture(baseQuery) {
  const { publicKey, privateKey } = crypto.generateKeyPairSync("ec", { namedCurve: "prime256v1" });
  const publicKeyPem = publicKey.export({ type: "spki", format: "pem" });
  const signer = crypto.createSign("SHA256");
  signer.update(baseQuery);
  signer.end();
  const sig = signer.sign(privateKey).toString("base64").replace(/\+/g, "-").replace(/\//g, "_");
  return { publicKeyPem, sig };
}

test("handleAdmobSsvCallback rejects unsigned trailing custom_data appended after key_id", async () => {
  const store = createInMemoryFirestoreEmulator();
  const baseQuery =
    "ad_network=5450213213286189855&ad_unit=12345&reward_amount=1&reward_item=cores" +
    "&timestamp=1700000000&transaction_id=tx_marker_1&user_id=pilot-test";
  const { publicKeyPem, sig } = createSignedAdmobSsvFixture(baseQuery);
  const fullQuery = `${baseQuery}&signature=${sig}&key_id=101&custom_data=${encodeURIComponent(
    JSON.stringify({ placement: "double_debrief_cores", runId: "inert_marker", baseDebriefCores: 250 })
  )}`;

  const res = await handleAdmobSsvCallback({
    rawQueryString: fullQuery,
    query: Object.fromEntries(new URLSearchParams(fullQuery)),
    publicKeyPem,
    store,
  });
  assert.equal(res.verified, false);
  assert.equal(res.code, "MALFORMED_QUERY");
  assert.equal(store.getWallet("pilot-test").atomCores, 0);
});

test("handleAdmobSsvCallback rejects unsigned trailing user_id appended after key_id", async () => {
  const store = createInMemoryFirestoreEmulator();
  const customData = JSON.stringify({
    placement: "double_debrief_cores",
    runId: "run_trailing_uid",
    baseDebriefCores: 200,
  });
  const baseQuery =
    `ad_network=5450213213286189855&ad_unit=12345&custom_data=${encodeURIComponent(customData)}` +
    "&reward_amount=1&reward_item=cores&timestamp=1700000000&transaction_id=tx_uid_1&user_id=pilot-legit";
  const { publicKeyPem, sig } = createSignedAdmobSsvFixture(baseQuery);
  const fullQuery = `${baseQuery}&signature=${sig}&key_id=101&user_id=pilot-attacker`;

  const res = await handleAdmobSsvCallback({
    rawQueryString: fullQuery,
    query: Object.fromEntries(new URLSearchParams(fullQuery)),
    publicKeyPem,
    store,
  });
  assert.equal(res.verified, false);
  assert.equal(res.code, "MALFORMED_QUERY");
  assert.equal(store.getWallet("pilot-legit").atomCores, 0);
  assert.equal(store.getWallet("pilot-attacker").atomCores, 0);
});

test("handleAdmobSsvCallback rejects duplicate parameters in signed content or trailing suffix", async () => {
  const store = createInMemoryFirestoreEmulator();
  const customData = JSON.stringify({
    placement: "double_debrief_cores",
    runId: "run_dup",
    baseDebriefCores: 150,
  });

  // Duplicate user_id inside signedContent
  const dupSignedQuery =
    `ad_network=5450213213286189855&ad_unit=12345&custom_data=${encodeURIComponent(customData)}` +
    "&reward_amount=1&reward_item=cores&timestamp=1700000000&transaction_id=tx_dup_1&user_id=pilot-a&user_id=pilot-b";
  const { publicKeyPem: pk1, sig: sig1 } = createSignedAdmobSsvFixture(dupSignedQuery);
  const dupSignedRes = await handleAdmobSsvCallback({
    rawQueryString: `${dupSignedQuery}&signature=${sig1}&key_id=101`,
    publicKeyPem: pk1,
    store,
  });
  assert.equal(dupSignedRes.verified, false);
  assert.equal(dupSignedRes.code, "DUPLICATE_PARAMETER");
  assert.equal(store.getWallet("pilot-a").atomCores, 0);
  assert.equal(store.getWallet("pilot-b").atomCores, 0);

  // Duplicate signature and key_id in trailing suffix
  const cleanBase =
    `ad_network=5450213213286189855&ad_unit=12345&custom_data=${encodeURIComponent(customData)}` +
    "&reward_amount=1&reward_item=cores&timestamp=1700000000&transaction_id=tx_dup_2&user_id=pilot-c";
  const { publicKeyPem: pk2, sig: sig2 } = createSignedAdmobSsvFixture(cleanBase);

  const dupSigRes = await handleAdmobSsvCallback({
    rawQueryString: `${cleanBase}&signature=${sig2}&signature=${sig2}&key_id=101`,
    publicKeyPem: pk2,
    store,
  });
  assert.equal(dupSigRes.verified, false);
  assert.equal(dupSigRes.code, "MALFORMED_QUERY");

  const dupKeyIdRes = await handleAdmobSsvCallback({
    rawQueryString: `${cleanBase}&signature=${sig2}&key_id=101&key_id=102`,
    publicKeyPem: pk2,
    store,
  });
  assert.equal(dupKeyIdRes.verified, false);
  assert.equal(dupKeyIdRes.code, "MALFORMED_QUERY");
  assert.equal(store.getWallet("pilot-c").atomCores, 0);
});

test("handleAdmobSsvCallback rejects second '?' in URL without truncating rawQueryString", async () => {
  const store = createInMemoryFirestoreEmulator();
  const baseQuery =
    "ad_network=5450213213286189855&ad_unit=12345&reward_amount=1&reward_item=cores" +
    "&timestamp=1700000000&transaction_id=tx_qmark_1&user_id=pilot-qmark";
  const { publicKeyPem, sig } = createSignedAdmobSsvFixture(baseQuery);

  const injectedCustomData = encodeURIComponent(
    JSON.stringify({ placement: "double_debrief_cores", runId: "run_qmark", baseDebriefCores: 300 })
  );
  const originalUrl = `/admobSsvCallback?${baseQuery}&signature=${sig}&key_id=101?custom_data=${injectedCustomData}`;
  const rawQueryString = extractRawQueryString(originalUrl);

  assert.equal(rawQueryString.includes("?custom_data="), true);
  assert.equal(parseAdmobSsvQuery(rawQueryString).ok, false);

  const res = await handleAdmobSsvCallback({
    rawQueryString,
    publicKeyPem,
    store,
  });
  assert.equal(res.verified, false);
  assert.equal(res.code, "MALFORMED_QUERY");
  assert.equal(store.getWallet("pilot-qmark").atomCores, 0);
});

test("handleAdmobSsvCallback ignores spoofed query object including array signature from Express qs", async () => {
  const store = createInMemoryFirestoreEmulator();
  const customData = JSON.stringify({
    placement: "double_debrief_cores",
    runId: "run_qs",
    baseDebriefCores: 120,
  });
  const baseQuery =
    `ad_network=5450213213286189855&ad_unit=12345&custom_data=${encodeURIComponent(customData)}` +
    "&reward_amount=1&reward_item=cores&timestamp=1700000000&transaction_id=tx_qs_1&user_id=pilot-qs";
  const { publicKeyPem, sig } = createSignedAdmobSsvFixture(baseQuery);
  const rawQueryString = `${baseQuery}&signature=${sig}&key_id=101`;

  // Even if Express qs produces arrays or spoofed fields in query, only signedContent is trusted
  const res = await handleAdmobSsvCallback({
    rawQueryString,
    query: {
      signature: [sig, "extra"],
      key_id: ["101", "999"],
      user_id: "pilot-attacker",
      transaction_id: "tx_forged",
      custom_data: JSON.stringify({ placement: "double_debrief_cores", baseDebriefCores: 2500 }),
    },
    publicKeyPem,
    store,
  });
  assert.equal(res.verified, true);
  assert.equal(res.code, "REWARD_GRANTED");
  assert.equal(res.coresAwarded, 120);
  assert.equal(store.getWallet("pilot-qs").atomCores, 120);
  assert.equal(store.getWallet("pilot-attacker").atomCores, 0);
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
