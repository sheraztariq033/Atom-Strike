"use strict";

const test = require("node:test");
const assert = require("node:assert/strict");
const crypto = require("node:crypto");
const {
  MAX_DEBRIEF_CORES,
  verifyPlayPurchase,
  handlePlayRtdnNotification,
  handleAdmobSsvCallback,
  spendAtomCoresForSkin,
  claimRunDebriefCores,
  claimRemoveAdsDoubleCores,
  consumeBonusDraftReroll,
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
  const runRewards = new Map();
  const draftRerolls = new Map();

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
    async claimRunDebriefCores({ uid, runId, wave, kills, bossesDefeated, coresToGrant, nowMs }) {
      const key = `${uid}:${runId}`;
      const existing = runRewards.get(key);
      const wallet = this.getWallet(uid);
      const ent = this.getEntitlements(uid);
      if (existing && existing.baseClaimedAtMs) {
        return {
          verified: false,
          code: "DUPLICATE_RUN_REWARD",
          reason: "Debrief Atom Cores have already been credited for this run.",
          wallet,
          entitlements: ent,
        };
      }
      const nextWallet = {
        ...wallet,
        atomCores: wallet.atomCores + coresToGrant,
        updatedAtMs: nowMs,
      };
      runRewards.set(key, {
        ...(existing || {}),
        runId,
        wave,
        kills,
        bossesDefeated,
        baseCoresAwarded: coresToGrant,
        baseClaimedAtMs: nowMs,
      });
      wallets.set(uid, nextWallet);
      return {
        verified: true,
        code: "DEBRIEF_CORES_CREDITED",
        coresAwarded: coresToGrant,
        wallet: nextWallet,
        entitlements: ent,
      };
    },
    async claimRemoveAdsDoubleCores({ uid, runId, fallbackCores, maxDebriefCores, nowMs }) {
      const key = `${uid}:${runId}`;
      const existing = runRewards.get(key);
      const wallet = this.getWallet(uid);
      const ent = this.getEntitlements(uid);
      if (!ent.removeAdsOwned) {
        return {
          verified: false,
          code: "REMOVE_ADS_NOT_OWNED",
          reason: "Remove Ads Pass is required.",
        };
      }
      if (existing && existing.doubleClaimed) {
        return {
          verified: false,
          code: "DUPLICATE_DOUBLE_CLAIM",
          reason: "2x debrief Atom Cores already claimed for this run.",
          wallet,
          entitlements: ent,
        };
      }
      const baseCores = existing && existing.baseCoresAwarded > 0 ? existing.baseCoresAwarded : fallbackCores;
      const coresToGrant = Math.max(0, Math.min(Number(baseCores) || 0, maxDebriefCores));
      if (coresToGrant <= 0) {
        return { verified: false, code: "INVALID_AMOUNT", reason: "No cores to double." };
      }
      const nextWallet = {
        ...wallet,
        atomCores: wallet.atomCores + coresToGrant,
        updatedAtMs: nowMs,
      };
      runRewards.set(key, {
        ...(existing || {}),
        runId,
        doubleClaimed: true,
        doubleCoresAwarded: coresToGrant,
        doubleClaimedAtMs: nowMs,
      });
      wallets.set(uid, nextWallet);
      return {
        verified: true,
        code: "DOUBLE_CORES_CREDITED",
        coresAwarded: coresToGrant,
        wallet: nextWallet,
        entitlements: ent,
      };
    },
    async consumeBonusDraftReroll({ uid, runId, draftStep, nowMs }) {
      const key = `${uid}:${runId}:${draftStep}`;
      const wallet = this.getWallet(uid);
      const ent = this.getEntitlements(uid);
      if (draftRerolls.has(key)) {
        return {
          verified: true,
          code: "ALREADY_CONSUMED",
          wallet,
          entitlements: ent,
        };
      }
      if ((wallet.bonusDraftRerolls || 0) < 1) {
        return {
          verified: false,
          code: "INSUFFICIENT_REROLLS",
          reason: "No Starter Kit bonus draft rerolls remaining.",
          wallet,
          entitlements: ent,
        };
      }
      const nextWallet = {
        ...wallet,
        bonusDraftRerolls: wallet.bonusDraftRerolls - 1,
        updatedAtMs: nowMs,
      };
      draftRerolls.set(key, { runId, draftStep, consumedAtMs: nowMs });
      wallets.set(uid, nextWallet);
      return {
        verified: true,
        code: "REROLL_CONSUMED",
        wallet: nextWallet,
        entitlements: ent,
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

test("claimRunDebriefCores validates formula cap and enforces runId idempotency", async () => {
  const store = createInMemoryFirestoreEmulator();

  // Normal run: wave=5 (125) + kills=48 (96) + bosses=1 (60) = 281
  const first = await claimRunDebriefCores({
    uid: "pilot-006",
    runId: "run_debrief_1",
    wave: 5,
    kills: 48,
    bossesDefeated: 1,
    store,
  });
  assert.equal(first.verified, true);
  assert.equal(first.code, "DEBRIEF_CORES_CREDITED");
  assert.equal(first.coresAwarded, 281);
  assert.equal(store.getWallet("pilot-006").atomCores, 281);

  // Duplicate claim for same runId must be rejected without crediting again
  const dup = await claimRunDebriefCores({
    uid: "pilot-006",
    runId: "run_debrief_1",
    wave: 5,
    kills: 48,
    bossesDefeated: 1,
    store,
  });
  assert.equal(dup.verified, false);
  assert.equal(dup.code, "DUPLICATE_RUN_REWARD");
  assert.equal(store.getWallet("pilot-006").atomCores, 281);

  // High telemetry run is capped at MAX_DEBRIEF_CORES (2500)
  const capped = await claimRunDebriefCores({
    uid: "pilot-006",
    runId: "run_debrief_capped",
    wave: 100,
    kills: 5000,
    bossesDefeated: 20,
    store,
  });
  assert.equal(capped.verified, true);
  assert.equal(capped.coresAwarded, MAX_DEBRIEF_CORES);
  assert.equal(store.getWallet("pilot-006").atomCores, 281 + MAX_DEBRIEF_CORES);

  // Negative stats are rejected
  const invalid = await claimRunDebriefCores({
    uid: "pilot-006",
    runId: "run_debrief_bad",
    wave: -1,
    kills: 10,
    bossesDefeated: 0,
    store,
  });
  assert.equal(invalid.verified, false);
  assert.equal(invalid.code, "INVALID_RUN_STATS");
});

test("claimRemoveAdsDoubleCores enforces removeAdsOwned and runId idempotency", async () => {
  const store = createInMemoryFirestoreEmulator();
  const playApi = {
    async getProductPurchase() {
      return { purchaseState: 0, acknowledgementState: 1 };
    },
    async acknowledgeProductPurchase() {},
  };

  // Without Remove Ads Pass, instant 2x claim must be rejected
  const denied = await claimRemoveAdsDoubleCores({
    uid: "pilot-007",
    runId: "run_double_1",
    baseDebriefCores: 200,
    store,
  });
  assert.equal(denied.verified, false);
  assert.equal(denied.code, "REMOVE_ADS_NOT_OWNED");
  assert.equal(store.getWallet("pilot-007").atomCores, 0);

  // Grant Remove Ads Pass and credit base debrief cores
  await verifyPlayPurchase({
    uid: "pilot-007",
    packageName: "com.aistudio.atomstrike.xrqvkn",
    productId: "atom_remove_ads_pass",
    purchaseToken: "tok_remove_ads_007",
    store,
    playApi,
  });
  await claimRunDebriefCores({
    uid: "pilot-007",
    runId: "run_double_1",
    wave: 4,
    kills: 30,
    bossesDefeated: 1, // 100 + 60 + 60 = 220
    store,
  });

  // Authoritative baseCoresAwarded (220) is used even if client sends tampered baseDebriefCores
  const doubled = await claimRemoveAdsDoubleCores({
    uid: "pilot-007",
    runId: "run_double_1",
    baseDebriefCores: 9999,
    store,
  });
  assert.equal(doubled.verified, true);
  assert.equal(doubled.code, "DOUBLE_CORES_CREDITED");
  assert.equal(doubled.coresAwarded, 220);
  assert.equal(store.getWallet("pilot-007").atomCores, 440);

  // Duplicate 2x claim for same runId must be rejected
  const dupDouble = await claimRemoveAdsDoubleCores({
    uid: "pilot-007",
    runId: "run_double_1",
    baseDebriefCores: 220,
    store,
  });
  assert.equal(dupDouble.verified, false);
  assert.equal(dupDouble.code, "DUPLICATE_DOUBLE_CLAIM");
  assert.equal(store.getWallet("pilot-007").atomCores, 440);
});

test("consumeBonusDraftReroll decrements Starter Kit rerolls with (runId, draftStep) idempotency", async () => {
  const store = createInMemoryFirestoreEmulator();
  const playApi = {
    async getProductPurchase() {
      return { purchaseState: 0, acknowledgementState: 1 };
    },
    async acknowledgeProductPurchase() {},
  };

  // Fails when player has zero bonus rerolls
  const empty = await consumeBonusDraftReroll({
    uid: "pilot-008",
    runId: "run_reroll_1",
    draftStep: 1,
    store,
  });
  assert.equal(empty.verified, false);
  assert.equal(empty.code, "INSUFFICIENT_REROLLS");

  // Grant Starter Kit (3 bonusDraftRerolls)
  await verifyPlayPurchase({
    uid: "pilot-008",
    packageName: "com.aistudio.atomstrike.xrqvkn",
    productId: "atom_starter_kit",
    purchaseToken: "tok_starter_008",
    store,
    playApi,
  });
  assert.equal(store.getWallet("pilot-008").bonusDraftRerolls, 3);

  // First reroll at step 1 decrements 3 -> 2
  const r1 = await consumeBonusDraftReroll({
    uid: "pilot-008",
    runId: "run_reroll_1",
    draftStep: 1,
    store,
  });
  assert.equal(r1.verified, true);
  assert.equal(r1.code, "REROLL_CONSUMED");
  assert.equal(store.getWallet("pilot-008").bonusDraftRerolls, 2);

  // Retry of same (runId, draftStep=1) is idempotent and does not decrement again
  const r1Retry = await consumeBonusDraftReroll({
    uid: "pilot-008",
    runId: "run_reroll_1",
    draftStep: 1,
    store,
  });
  assert.equal(r1Retry.verified, true);
  assert.equal(r1Retry.code, "ALREADY_CONSUMED");
  assert.equal(store.getWallet("pilot-008").bonusDraftRerolls, 2);

  // Next step decrements 2 -> 1
  const r2 = await consumeBonusDraftReroll({
    uid: "pilot-008",
    runId: "run_reroll_1",
    draftStep: 2,
    store,
  });
  assert.equal(r2.verified, true);
  assert.equal(r2.code, "REROLL_CONSUMED");
  assert.equal(store.getWallet("pilot-008").bonusDraftRerolls, 1);
});
