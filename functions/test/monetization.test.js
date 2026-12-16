"use strict";

const test = require("node:test");
const assert = require("node:assert/strict");
const crypto = require("node:crypto");
const {
  verifyPlayPurchase,
  handlePlayRtdnNotification,
  handleAdmobSsvCallback,
  spendAtomCoresForSkin,
  consumeBonusDraftReroll,
  claimRemoveAdsDebriefBonus,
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
    async getWalletAndEntitlements(uid) {
      return {
        wallet: this.getWallet(uid),
        entitlements: this.getEntitlements(uid),
      };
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
    async consumeBonusDraftReroll({ uid, nowMs }) {
      const wallet = this.getWallet(uid);
      if (wallet.bonusDraftRerolls <= 0) {
        return { verified: false, code: "NO_BONUS_REROLLS", reason: "No Starter Kit draft rerolls remaining." };
      }
      const nextWallet = {
        ...wallet,
        bonusDraftRerolls: wallet.bonusDraftRerolls - 1,
        updatedAtMs: nowMs,
      };
      wallets.set(uid, nextWallet);
      return { verified: true, code: "REROLL_CONSUMED", wallet: nextWallet };
    },
    async claimRemoveAdsDebriefBonus({ uid, runId, coresToGrant, nowMs }) {
      const ent = this.getEntitlements(uid);
      if (!ent.removeAdsOwned) {
        return {
          verified: false,
          code: "REMOVE_ADS_REQUIRED",
          reason: "Remove Ads Pass entitlement is required for instant 2x debrief claims.",
        };
      }
      const key = `${uid}:remove_ads_debrief_${runId}`;
      if (adRewards.has(key)) {
        return {
          verified: false,
          code: "ALREADY_CLAIMED",
          reason: "2x debrief Atom Cores already claimed for this run.",
        };
      }
      const wallet = this.getWallet(uid);
      const nextWallet = {
        ...wallet,
        atomCores: wallet.atomCores + coresToGrant,
        updatedAtMs: nowMs,
      };
      adRewards.set(key, { placement: "double_debrief_cores", runId, coresAwarded: coresToGrant, verifiedAtMs: nowMs });
      wallets.set(uid, nextWallet);
      return {
        verified: true,
        code: "REWARD_GRANTED",
        coresAwarded: coresToGrant,
        wallet: nextWallet,
      };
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

test("verifyPlayPurchase returns consumable metadata and supports idempotent ALREADY_OWNED_SYNCED during restore", async () => {
  const store = createInMemoryFirestoreEmulator();
  const playApi = {
    async getProductPurchase() {
      return { purchaseState: 0, acknowledgementState: 1, orderId: "GPA.RESTORE-001" };
    },
    async acknowledgeProductPurchase() {},
  };

  const nonConsumable = await verifyPlayPurchase({
    uid: "pilot-restore-1",
    packageName: "com.aistudio.atomstrike.xrqvkn",
    productId: "atom_remove_ads_pass",
    purchaseToken: "tok_remove_ads_1",
    store,
    playApi,
  });
  assert.equal(nonConsumable.verified, true);
  assert.equal(nonConsumable.consumable, false);

  // Same user restoring the acknowledged token gets ALREADY_OWNED_SYNCED without re-granting
  const restored = await verifyPlayPurchase({
    uid: "pilot-restore-1",
    packageName: "com.aistudio.atomstrike.xrqvkn",
    productId: "atom_remove_ads_pass",
    purchaseToken: "tok_remove_ads_1",
    isRestore: true,
    store,
    playApi,
  });
  assert.equal(restored.verified, true);
  assert.equal(restored.code, "ALREADY_OWNED_SYNCED");
  assert.equal(restored.consumable, false);
  assert.equal(restored.entitlements.removeAdsOwned, true);

  // Different user attempting to restore the same token must still be rejected
  const stolen = await verifyPlayPurchase({
    uid: "pilot-other-2",
    packageName: "com.aistudio.atomstrike.xrqvkn",
    productId: "atom_remove_ads_pass",
    purchaseToken: "tok_remove_ads_1",
    isRestore: true,
    store,
    playApi,
  });
  assert.equal(stolen.verified, false);
  assert.equal(stolen.code, "DUPLICATE_TOKEN");

  // Consumable SKU returns consumable: true
  const pack = await verifyPlayPurchase({
    uid: "pilot-restore-1",
    packageName: "com.aistudio.atomstrike.xrqvkn",
    productId: "atom_cores_1000",
    purchaseToken: "tok_pack_1000",
    store,
    playApi,
  });
  assert.equal(pack.verified, true);
  assert.equal(pack.consumable, true);
});

test("consumeBonusDraftReroll decrements Starter Kit rerolls transactionally and rejects at zero", async () => {
  const store = createInMemoryFirestoreEmulator();
  const playApi = {
    async getProductPurchase() {
      return { purchaseState: 0, acknowledgementState: 0, orderId: "GPA.STARTER-1" };
    },
    async acknowledgeProductPurchase() {},
  };

  const starter = await verifyPlayPurchase({
    uid: "pilot-starter-1",
    packageName: "com.aistudio.atomstrike.xrqvkn",
    productId: "atom_starter_kit",
    purchaseToken: "tok_starter_kit_1",
    store,
    playApi,
  });
  assert.equal(starter.verified, true);
  assert.equal(starter.consumable, true);
  assert.equal(store.getWallet("pilot-starter-1").bonusDraftRerolls, 3);

  for (let expected = 2; expected >= 0; expected--) {
    const res = await consumeBonusDraftReroll({ uid: "pilot-starter-1", store });
    assert.equal(res.verified, true);
    assert.equal(res.code, "REROLL_CONSUMED");
    assert.equal(res.wallet.bonusDraftRerolls, expected);
  }

  const exhausted = await consumeBonusDraftReroll({ uid: "pilot-starter-1", store });
  assert.equal(exhausted.verified, false);
  assert.equal(exhausted.code, "NO_BONUS_REROLLS");
});

test("claimRemoveAdsDebriefBonus verifies entitlement, clamps to 2500, credits wallet, and enforces one claim per runId", async () => {
  const store = createInMemoryFirestoreEmulator();
  const playApi = {
    async getProductPurchase() {
      return { purchaseState: 0, acknowledgementState: 0, orderId: "GPA.NOADS-1" };
    },
    async acknowledgeProductPurchase() {},
  };

  // Without Remove Ads Pass, claim must be rejected
  const denied = await claimRemoveAdsDebriefBonus({
    uid: "pilot-noads-1",
    runId: "run_100",
    baseDebriefCores: 350,
    store,
  });
  assert.equal(denied.verified, false);
  assert.equal(denied.code, "REMOVE_ADS_REQUIRED");

  // Grant Remove Ads Pass
  await verifyPlayPurchase({
    uid: "pilot-noads-1",
    packageName: "com.aistudio.atomstrike.xrqvkn",
    productId: "atom_remove_ads_pass",
    purchaseToken: "tok_noads_1",
    store,
    playApi,
  });

  // Claim with excessive baseDebriefCores is clamped to 2500
  const granted = await claimRemoveAdsDebriefBonus({
    uid: "pilot-noads-1",
    runId: "run_100",
    baseDebriefCores: 9999,
    store,
  });
  assert.equal(granted.verified, true);
  assert.equal(granted.code, "REWARD_GRANTED");
  assert.equal(granted.coresAwarded, 2500);
  assert.equal(store.getWallet("pilot-noads-1").atomCores, 2500);

  // Duplicate claim for same runId is rejected
  const duplicate = await claimRemoveAdsDebriefBonus({
    uid: "pilot-noads-1",
    runId: "run_100",
    baseDebriefCores: 250,
    store,
  });
  assert.equal(duplicate.verified, false);
  assert.equal(duplicate.code, "ALREADY_CLAIMED");
  assert.equal(store.getWallet("pilot-noads-1").atomCores, 2500);
});
