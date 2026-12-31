"use strict";

const test = require("node:test");
const assert = require("node:assert/strict");
const crypto = require("node:crypto");
const Module = require("node:module");
const {
  EXPECTED_PACKAGE_NAME,
  MAX_DEBRIEF_CORES,
  extractRawQueryString,
  parseAdmobSsvQuery,
  hashPurchaseToken,
  PRODUCT_CATALOG,
  SKIN_CORE_PRICES,
  AD_REWARD_CATALOG,
  computeServerDebriefCores,
  isValidFirestoreDocId,
  normalizeSsvQuery,
  verifyPlayPurchase,
  handlePlayRtdnNotification,
  handleAdmobSsvCallback,
  spendAtomCores,
  spendAtomCoresForSkin,
  claimRunDebriefCores,
  claimRemoveAdsDoubleCores,
  consumeBonusDraftReroll,
  claimRemoveAdsDebriefBonus,
  spendAtomCoresForItem,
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
  const adRunClaims = new Map();
  const adDailyCaps = new Map();
  const serverRuns = new Map();
  const runRewards = new Map();
  const draftRerolls = new Map();
  const debriefBonuses = new Map();

  return {
    seedServerRun(uid, runId, runData) {
      serverRuns.set(`${uid}:${runId}`, { ...runData });
    },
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
    async recordVerifiedAdReward({ uid, txId, placement, runId, placementConfig, utcDateKey, nowMs }) {
      const config = placementConfig || AD_REWARD_CATALOG[placement];
      const dateKey = utcDateKey || new Date(nowMs).toISOString().slice(0, 10);

      if (adRewards.has(`${uid}:${txId}`)) {
        return { status: "DUPLICATE_TRANSACTION", coresAwarded: 0 };
      }

      let runRecord = null;
      if (config.requiresRunId) {
        if (adRunClaims.has(`${uid}:${runId}`)) {
          return {
            status: "DUPLICATE_RUN_CLAIM",
            coresAwarded: 0,
            reason: "Reward has already been claimed for this run.",
          };
        }
        runRecord = serverRuns.get(`${uid}:${runId}`) || null;
        if (!runRecord) {
          return {
            status: "RUN_NOT_FOUND",
            coresAwarded: 0,
            reason: "No verified server run record exists for this runId.",
          };
        }
      }

      const coresToGrant = config.requiresRunId ? computeServerDebriefCores(runRecord, config) : 0;
      const capKey = `${uid}:${dateKey}_${placement}`;
      const dailyCap = adDailyCaps.get(capKey) || { claims: 0, coresAwarded: 0 };
      if (dailyCap.claims >= config.maxDailyClaims || dailyCap.coresAwarded + coresToGrant > config.maxDailyCores) {
        return {
          status: "DAILY_CAP_EXCEEDED",
          coresAwarded: 0,
          reason: "Daily rewarded ad cap exceeded.",
        };
      }

      const wallet = this.getWallet(uid);
      const nextWallet = {
        ...wallet,
        atomCores: wallet.atomCores + coresToGrant,
        updatedAtMs: nowMs,
      };
      adRewards.set(`${uid}:${txId}`, { placement, runId, coresAwarded: coresToGrant, verifiedAtMs: nowMs });
      if (config.requiresRunId) {
        adRunClaims.set(`${uid}:${runId}`, { runId, txId, placement, coresAwarded: coresToGrant, claimedAtMs: nowMs });
      }
      adDailyCaps.set(capKey, {
        dateKey,
        placement,
        claims: dailyCap.claims + 1,
        coresAwarded: dailyCap.coresAwarded + coresToGrant,
        updatedAtMs: nowMs,
      });
      wallets.set(uid, nextWallet);
      return { status: "REWARD_GRANTED", coresAwarded: coresToGrant, wallet: nextWallet };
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
    async consumeBonusDraftReroll({ uid, idempotencyKey, runId, wave, draftStep, nowMs }) {
      const wallet = this.getWallet(uid);
      const ent = this.getEntitlements(uid);
      const hasIdempotencyKey = idempotencyKey !== undefined || runId !== undefined;
      const key = hasIdempotencyKey
        ? idempotencyKey
          ? `${uid}:${idempotencyKey}`
          : `${uid}:${runId}:${draftStep}`
        : null;
      if (key && draftRerolls.has(key)) {
        return {
          verified: true,
          code: wave !== undefined ? "DUPLICATE_REROLL" : "ALREADY_CONSUMED",
          duplicate: true,
          message: "Starter Kit reroll already redeemed for this wave.",
          wallet,
          entitlements: ent,
        };
      }
      if ((wallet.bonusDraftRerolls || 0) <= 0) {
        return {
          verified: false,
          code: wave !== undefined || !hasIdempotencyKey ? "NO_BONUS_REROLLS" : "INSUFFICIENT_REROLLS",
          reason: "No Starter Kit draft rerolls remaining.",
          wallet,
          entitlements: ent,
        };
      }
      const nextWallet = {
        ...wallet,
        bonusDraftRerolls: wallet.bonusDraftRerolls - 1,
        updatedAtMs: nowMs,
      };
      if (key) {
        draftRerolls.set(key, { runId, wave: wave ?? null, draftStep: draftStep ?? null, consumedAtMs: nowMs });
      }
      wallets.set(uid, nextWallet);
      return {
        verified: true,
        code: "REROLL_CONSUMED",
        duplicate: false,
        message: "Starter Kit draft reroll verified and applied.",
        wallet: nextWallet,
        entitlements: ent,
      };
    },
    async claimRemoveAdsDebriefBonus({ uid, runId, coresToGrant, nowMs }) {
      const wallet = this.getWallet(uid);
      const ent = this.getEntitlements(uid);
      if (!ent.removeAdsOwned) {
        return {
          verified: false,
          code: "REMOVE_ADS_NOT_OWNED",
          reason: "Remove Ads Pass is required for ad-free 2x debrief bonus.",
        };
      }
      const key = `${uid}:${runId}`;
      if (debriefBonuses.has(key)) {
        return {
          verified: true,
          code: "DUPLICATE_CLAIM",
          duplicate: true,
          coresAwarded: 0,
          message: "2x debrief Atom Cores already claimed for this run.",
          wallet,
        };
      }
      const nextWallet = {
        ...wallet,
        atomCores: wallet.atomCores + coresToGrant,
        updatedAtMs: nowMs,
      };
      debriefBonuses.set(key, { runId, coresAwarded: coresToGrant, claimedAtMs: nowMs });
      wallets.set(uid, nextWallet);
      return {
        verified: true,
        code: "BONUS_GRANTED",
        duplicate: false,
        coresAwarded: coresToGrant,
        message: `Remove Ads Pass verified — +${coresToGrant} Atom Cores credited.`,
        wallet: nextWallet,
      };
    },
    async spendCoresForPack({ uid, packId, pack, nowMs }) {
      const wallet = this.getWallet(uid);
      if (wallet.atomCores < pack.cost) {
        return { verified: false, code: "INSUFFICIENT_CORES", reason: "Insufficient Atom Cores." };
      }
      const nextWallet = {
        ...wallet,
        atomCores: wallet.atomCores - pack.cost,
        bonusDraftRerolls: wallet.bonusDraftRerolls + (pack.bonusDraftRerolls || 0),
        updatedAtMs: nowMs,
      };
      wallets.set(uid, nextWallet);
      return {
        verified: true,
        code: "FULFILLED",
        packId,
        alloyGranted: pack.alloyGranted || 0,
        bonusDraftRerollsGranted: pack.bonusDraftRerolls || 0,
        wallet: nextWallet,
      };
    },
    async spendCoresForItem({ uid, itemId, sku, nowMs }) {
      const wallet = this.getWallet(uid);
      const ent = this.getEntitlements(uid);
      const cost = sku.cost;
      if (wallet.atomCores < cost) {
        return { verified: false, code: "INSUFFICIENT_CORES", reason: "Insufficient Atom Cores." };
      }
      const nextWallet = {
        ...wallet,
        atomCores: wallet.atomCores - cost,
        bonusDraftRerolls: wallet.bonusDraftRerolls + (sku.bonusDraftRerolls || 0),
        updatedAtMs: nowMs,
      };
      wallets.set(uid, nextWallet);
      return {
        verified: true,
        code: "PURCHASED",
        itemId,
        alloyGranted: sku.alloyGranted || 0,
        bonusRerollsGranted: sku.bonusDraftRerolls || 0,
        wallet: nextWallet,
        entitlements: ent,
      };
    },
  };
}

test("verifyPlayPurchase validates valid token, acknowledges server-side, and grants entitlements", async () => {
  const store = createInMemoryFirestoreEmulator();
  let acknowledgedCount = 0;
  const observedPackages = [];
  const playApi = {
    async getProductPurchase({ packageName }) {
      observedPackages.push(packageName);
      return { purchaseState: 0, acknowledgementState: 0, orderId: "GPA.1111-2222-3333" };
    },
    async acknowledgeProductPurchase({ packageName }) {
      observedPackages.push(packageName);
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
  assert.deepEqual(observedPackages, [EXPECTED_PACKAGE_NAME, EXPECTED_PACKAGE_NAME]);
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

function buildSignedSsvRequest({ privateKey, txId, uid, customDataObj, keyId = "101" }) {
  const customData = typeof customDataObj === "string" ? customDataObj : JSON.stringify(customDataObj);
  const baseQuery = `ad_network=5450213213286189855&ad_unit=12345&custom_data=${encodeURIComponent(
    customData
  )}&reward_amount=1&reward_item=cores&timestamp=1700000000&transaction_id=${encodeURIComponent(
    txId
  )}&user_id=${encodeURIComponent(uid)}`;

  const signer = crypto.createSign("SHA256");
  signer.update(baseQuery);
  signer.end();
  const sig = signer.sign(privateKey).toString("base64").replace(/\+/g, "-").replace(/\//g, "_");
  const rawQueryString = `${baseQuery}&signature=${sig}&key_id=${keyId}`;
  const query = {
    signature: sig,
    key_id: keyId,
    transaction_id: txId,
    user_id: uid,
    custom_data: customData,
  };
  return { rawQueryString, query };
}

test("handleAdmobSsvCallback ignores client baseDebriefCores, grants server-authoritative run reward once, and blocks replays", async () => {
  const store = createInMemoryFirestoreEmulator();
  const { publicKey, privateKey } = crypto.generateKeyPairSync("ec", { namedCurve: "prime256v1" });
  const publicKeyPem = publicKey.export({ type: "spki", format: "pem" });

  // Server recorded 120 debrief cores for run_42; untrusted client claims 2500 in legacy custom_data
  store.seedServerRun("pilot-004", "run_42", { debriefCores: 120 });

  const req1 = buildSignedSsvRequest({
    privateKey,
    txId: "tx_ssv_99",
    uid: "pilot-004",
    customDataObj: {
      placement: "double_debrief_cores",
      runId: "run_42",
      baseDebriefCores: 2500,
    },
  });

  const first = await handleAdmobSsvCallback({
    rawQueryString: req1.rawQueryString,
    query: req1.query,
    publicKeyPem,
    store,
  });
  assert.equal(first.verified, true);
  assert.equal(first.code, "REWARD_GRANTED");
  assert.equal(first.coresAwarded, 120);
  assert.equal(store.getWallet("pilot-004").atomCores, 120);

  // Replay with same transaction_id must not double-grant
  const replay = await handleAdmobSsvCallback({
    rawQueryString: req1.rawQueryString,
    query: req1.query,
    publicKeyPem,
    store,
  });
  assert.equal(replay.verified, true);
  assert.equal(replay.code, "DUPLICATE_TRANSACTION");
  assert.equal(replay.coresAwarded, 0);
  assert.equal(store.getWallet("pilot-004").atomCores, 120);

  // Second signed callback with a new transaction_id for the same runId must be rejected
  const req2 = buildSignedSsvRequest({
    privateKey,
    txId: "tx_ssv_100",
    uid: "pilot-004",
    customDataObj: {
      placement: "double_debrief_cores",
      runId: "run_42",
      baseDebriefCores: 2500,
    },
  });
  const duplicateRun = await handleAdmobSsvCallback({
    rawQueryString: req2.rawQueryString,
    query: req2.query,
    publicKeyPem,
    store,
  });
  assert.equal(duplicateRun.verified, false);
  assert.equal(duplicateRun.code, "DUPLICATE_RUN_CLAIM");
  assert.equal(duplicateRun.coresAwarded, 0);
  assert.equal(store.getWallet("pilot-004").atomCores, 120);

  // Tampered query must fail signature check
  const tampered = await handleAdmobSsvCallback({
    rawQueryString: req1.rawQueryString.replace("2500", "9999"),
    query: req1.query,
    publicKeyPem,
    store,
  });
  assert.equal(tampered.verified, false);
  assert.equal(tampered.code, "INVALID_SIGNATURE");
});

test("handleAdmobSsvCallback rejects nonexistent runId with inflated baseDebriefCores and mints 0 cores", async () => {
  const store = createInMemoryFirestoreEmulator();
  const { publicKey, privateKey } = crypto.generateKeyPairSync("ec", { namedCurve: "prime256v1" });
  const publicKeyPem = publicKey.export({ type: "spki", format: "pem" });

  // Server recorded 180 debrief cores for run_42; untrusted client claims 2500 in legacy custom_data
  store.seedServerRun("pilot-004", "run_42", { debriefCores: 180 });

  const customData = JSON.stringify({
    placement: "double_debrief_cores",
    runId: "nonexistent_run_marker",
    baseDebriefCores: 2500,
  });

  const req1 = buildSignedSsvRequest({
    privateKey,
    txId: "tx_forged_1",
    uid: "pilot-forger",
    customDataObj: customData,
  });
  const res1 = await handleAdmobSsvCallback({
    rawQueryString: req1.rawQueryString,
    query: req1.query,
    publicKeyPem,
    store,
  });
  assert.equal(res1.verified, false);
  assert.equal(res1.code, "RUN_NOT_FOUND");
  assert.equal(res1.coresAwarded, 0);
  assert.equal(store.getWallet("pilot-forger").atomCores, 0);

  // Second callback for same nonexistent runId is also rejected
  const req2 = buildSignedSsvRequest({
    privateKey,
    txId: "tx_forged_2",
    uid: "pilot-forger",
    customDataObj: customData,
  });
  const res2 = await handleAdmobSsvCallback({
    rawQueryString: req2.rawQueryString,
    query: req2.query,
    publicKeyPem,
    store,
  });
  assert.equal(res2.verified, false);
  assert.equal(res2.coresAwarded, 0);
  assert.equal(store.getWallet("pilot-forger").atomCores, 0);
});

test("handleAdmobSsvCallback fails closed on missing or malformed runId for double_debrief_cores", async () => {
  const store = createInMemoryFirestoreEmulator();
  const { publicKey, privateKey } = crypto.generateKeyPairSync("ec", { namedCurve: "prime256v1" });
  const publicKeyPem = publicKey.export({ type: "spki", format: "pem" });

  const badRunIds = ["", "   ", "../escape", "run/with/slash"];
  for (let idx = 0; idx < badRunIds.length; idx += 1) {
    const badRunId = badRunIds[idx];
    const req = buildSignedSsvRequest({
      privateKey,
      txId: `tx_bad_run_${idx}`,
      uid: "pilot-bad-run",
      customDataObj: { placement: "double_debrief_cores", runId: badRunId, baseDebriefCores: 500 },
    });
    const res = await handleAdmobSsvCallback({
      rawQueryString: req.rawQueryString,
      query: req.query,
      publicKeyPem,
      store,
    });
    assert.equal(res.verified, false);
    assert.equal(res.code, "INVALID_RUN_ID");
    assert.equal(res.coresAwarded, 0);
  }
  assert.equal(store.getWallet("pilot-bad-run").atomCores, 0);
});

function buildSignedSsvTestRequest({ privateKey, txId, uid, customDataObj, keyId = "101" }) {
  const customData = typeof customDataObj === "string" ? customDataObj : JSON.stringify(customDataObj);
  const baseQuery = `ad_network=5450213213286189855&ad_unit=12345&custom_data=${encodeURIComponent(
    customData
  )}&reward_amount=1&reward_item=cores&timestamp=1700000000&transaction_id=${encodeURIComponent(
    txId
  )}&user_id=${encodeURIComponent(uid)}`;

  const signer = crypto.createSign("SHA256");
  signer.update(baseQuery);
  signer.end();
  const sig = signer.sign(privateKey).toString("base64").replace(/\+/g, "-").replace(/\//g, "_");
  const rawQueryString = `${baseQuery}&signature=${sig}&key_id=${keyId}`;
  const query = {
    signature: sig,
    key_id: keyId,
    transaction_id: txId,
    user_id: uid,
    custom_data: customData,
  };
  return { rawQueryString, query };
}

test("handleAdmobSsvCallback rejects nonexistent runId and duplicate runId claims", async () => {
  const store = createInMemoryFirestoreEmulator();
  const { publicKey, privateKey } = crypto.generateKeyPairSync("ec", { namedCurve: "prime256v1" });
  const publicKeyPem = publicKey.export({ type: "spki", format: "pem" });

  const missingReq = buildSignedSsvTestRequest({
    privateKey,
    txId: "tx_forged_1",
    uid: "pilot-forger",
    customDataObj: { placement: "double_debrief_cores", runId: "nonexistent_run", baseDebriefCores: 2500 },
  });
  const missingRes = await handleAdmobSsvCallback({
    rawQueryString: missingReq.rawQueryString,
    query: missingReq.query,
    publicKeyPem,
    store,
  });
  assert.equal(missingRes.verified, false);
  assert.equal(missingRes.code, "RUN_NOT_FOUND");
  assert.equal(missingRes.coresAwarded, 0);
  assert.equal(store.getWallet("pilot-forger").atomCores, 0);

  store.seedServerRun("pilot-forger", "run_once", { debriefCores: 120 });
  const firstReq = buildSignedSsvTestRequest({
    privateKey,
    txId: "tx_once_1",
    uid: "pilot-forger",
    customDataObj: { placement: "double_debrief_cores", runId: "run_once" },
  });
  const firstRes = await handleAdmobSsvCallback({
    rawQueryString: firstReq.rawQueryString,
    query: firstReq.query,
    publicKeyPem,
    store,
  });
  assert.equal(firstRes.verified, true);
  assert.equal(firstRes.coresAwarded, 120);

  const dupRunReq = buildSignedSsvTestRequest({
    privateKey,
    txId: "tx_once_2",
    uid: "pilot-forger",
    customDataObj: { placement: "double_debrief_cores", runId: "run_once" },
  });
  const dupRunRes = await handleAdmobSsvCallback({
    rawQueryString: dupRunReq.rawQueryString,
    query: dupRunReq.query,
    publicKeyPem,
    store,
  });
  assert.equal(dupRunRes.verified, false);
  assert.equal(dupRunRes.code, "DUPLICATE_RUN_CLAIM");
  assert.equal(store.getWallet("pilot-forger").atomCores, 120);
});

test("handleAdmobSsvCallback enforces server daily reward cap and allows non-currency placements", async () => {
  const store = createInMemoryFirestoreEmulator();
  const { publicKey, privateKey } = crypto.generateKeyPairSync("ec", { namedCurve: "prime256v1" });
  const publicKeyPem = publicKey.export({ type: "spki", format: "pem" });
  const day1Ms = Date.UTC(2026, 5, 1, 12, 0, 0);

  for (let i = 1; i <= 7; i += 1) {
    const runId = `run_cap_${i}`;
    store.seedServerRun("pilot-cap", runId, { debriefCores: 999 });
    const req = buildSignedSsvTestRequest({
      privateKey,
      txId: `tx_cap_${i}`,
      uid: "pilot-cap",
      customDataObj: { placement: "double_debrief_cores", runId },
    });
    const res = await handleAdmobSsvCallback({
      rawQueryString: req.rawQueryString,
      query: req.query,
      publicKeyPem,
      store,
      nowMs: day1Ms + i * 1000,
    });
    if (i <= 6) {
      assert.equal(res.verified, true);
      assert.equal(res.coresAwarded, 250);
    } else {
      assert.equal(res.verified, false);
      assert.equal(res.code, "DAILY_CAP_EXCEEDED");
      assert.equal(res.coresAwarded, 0);
    }
  }
  assert.equal(store.getWallet("pilot-cap").atomCores, 1500);

  for (const placement of ["bonus_draft_reroll", "second_wind_revive"]) {
    const req = buildSignedSsvTestRequest({
      privateKey,
      txId: `tx_non_currency_${placement}`,
      uid: "pilot-cap",
      customDataObj: { placement, runId: "" },
    });
    const res = await handleAdmobSsvCallback({
      rawQueryString: req.rawQueryString,
      query: req.query,
      publicKeyPem,
      store,
      nowMs: day1Ms + 99999,
    });
    assert.equal(res.verified, true);
    assert.equal(res.code, "REWARD_GRANTED");
    assert.equal(res.coresAwarded, 0);
  }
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
  store.seedServerRun("pilot-qs", "run_qs", { debriefCores: 120 });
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

  // Spoofed string fields in query are ignored in favor of signedContent from rawQueryString
  const res = await handleAdmobSsvCallback({
    rawQueryString,
    query: {
      signature: sig,
      key_id: "101",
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

  // Express qs array pollution in query is rejected fail-closed before touching store
  const arrayRes = await handleAdmobSsvCallback({
    rawQueryString,
    query: {
      signature: [sig, "extra"],
      key_id: ["101", "999"],
      user_id: "pilot-attacker",
      transaction_id: "tx_forged",
    },
    publicKeyPem,
    store,
  });
  assert.equal(arrayRes.verified, false);
  assert.equal(arrayRes.code, "INVALID_PARAMETERS");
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

test("consumeBonusDraftReroll decrements Starter Kit rerolls atomically and enforces run+wave idempotency", async () => {
  const store = createInMemoryFirestoreEmulator();
  const playApi = {
    async getProductPurchase() {
      return { purchaseState: 0, acknowledgementState: 1 };
    },
    async acknowledgeProductPurchase() {},
  };

  await verifyPlayPurchase({
    uid: "pilot-006",
    packageName: "com.aistudio.atomstrike.xrqvkn",
    productId: "atom_starter_kit",
    purchaseToken: "tok_starter_006",
    store,
    playApi,
  });
  assert.equal(store.getWallet("pilot-006").bonusDraftRerolls, 3);

  const first = await consumeBonusDraftReroll({
    uid: "pilot-006",
    runId: "run_alpha",
    wave: 2,
    store,
  });
  assert.equal(first.verified, true);
  assert.equal(first.code, "REROLL_CONSUMED");
  assert.equal(first.duplicate, false);
  assert.equal(store.getWallet("pilot-006").bonusDraftRerolls, 2);

  // Replaying same runId + wave must be idempotent and not decrement again
  const replay = await consumeBonusDraftReroll({
    uid: "pilot-006",
    runId: "run_alpha",
    wave: 2,
    store,
  });
  assert.equal(replay.verified, true);
  assert.equal(replay.code, "DUPLICATE_REROLL");
  assert.equal(replay.duplicate, true);
  assert.equal(store.getWallet("pilot-006").bonusDraftRerolls, 2);

  // Consuming on subsequent waves drains remaining balance and then fails closed
  await consumeBonusDraftReroll({ uid: "pilot-006", runId: "run_alpha", wave: 3, store });
  await consumeBonusDraftReroll({ uid: "pilot-006", runId: "run_alpha", wave: 4, store });
  assert.equal(store.getWallet("pilot-006").bonusDraftRerolls, 0);

  const exhausted = await consumeBonusDraftReroll({
    uid: "pilot-006",
    runId: "run_alpha",
    wave: 5,
    store,
  });
  assert.equal(exhausted.verified, false);
  assert.equal(exhausted.code, "NO_BONUS_REROLLS");
});

test("claimRemoveAdsDebriefBonus verifies Remove Ads entitlement, caps at 2500 cores, and blocks replay", async () => {
  const store = createInMemoryFirestoreEmulator();
  const playApi = {
    async getProductPurchase() {
      return { purchaseState: 0, acknowledgementState: 1 };
    },
    async acknowledgeProductPurchase() {},
  };

  // Without Remove Ads Pass, claim must be rejected
  const denied = await claimRemoveAdsDebriefBonus({
    uid: "pilot-007",
    runId: "run_denied",
    baseDebriefCores: 200,
    store,
  });
  assert.equal(denied.verified, false);
  assert.equal(denied.code, "REMOVE_ADS_NOT_OWNED");
  assert.equal(store.getWallet("pilot-007").atomCores, 0);

  // Grant Remove Ads Pass
  await verifyPlayPurchase({
    uid: "pilot-007",
    packageName: "com.aistudio.atomstrike.xrqvkn",
    productId: "atom_remove_ads_pass",
    purchaseToken: "tok_remove_ads_007",
    store,
    playApi,
  });

  // Claim with baseDebriefCores above cap must cap at 2500
  const granted = await claimRemoveAdsDebriefBonus({
    uid: "pilot-007",
    runId: "run_cap_test",
    baseDebriefCores: 9999,
    store,
  });
  assert.equal(granted.verified, true);
  assert.equal(granted.code, "BONUS_GRANTED");
  assert.equal(granted.coresAwarded, 2500);
  assert.equal(store.getWallet("pilot-007").atomCores, 2500);

  // Replaying the same runId returns an idempotent duplicate response without extra cores
  const replay = await claimRemoveAdsDebriefBonus({
    uid: "pilot-007",
    runId: "run_cap_test",
    baseDebriefCores: 9999,
    store,
  });
  assert.equal(replay.verified, true);
  assert.equal(replay.code, "DUPLICATE_CLAIM");
  assert.equal(replay.duplicate, true);
  assert.equal(replay.coresAwarded, 0);
  assert.equal(store.getWallet("pilot-007").atomCores, 2500);
});

test("spendAtomCores validates and fulfills exclusive skins and tactical packs atomically", async () => {
  const store = createInMemoryFirestoreEmulator();
  const playApi = {
    async getProductPurchase() {
      return { purchaseState: 0, acknowledgementState: 1 };
    },
    async acknowledgeProductPurchase() {},
  };

  await verifyPlayPurchase({
    uid: "pilot-006",
    packageName: "com.aistudio.atomstrike.xrqvkn",
    productId: "atom_cores_5750",
    purchaseToken: "tok_cores_5750_packs",
    store,
    playApi,
  });

  // Unlock shop-exclusive skin EMERALD_VECTOR (2200 cores)
  const exclusiveSkinRes = await spendAtomCores({
    uid: "pilot-006",
    itemId: "EMERALD_VECTOR",
    store,
  });
  assert.equal(exclusiveSkinRes.verified, true);
  assert.equal(store.getWallet("pilot-006").atomCores, 5750 - 2200);
  assert.deepEqual(store.getEntitlements("pilot-006").ownedSkins, ["EMERALD_VECTOR"]);

  // Purchase Draft Reroll Pack (400 cores -> +5 rerolls)
  const rerollPackRes = await spendAtomCores({
    uid: "pilot-006",
    itemId: "pack_tactical_rerolls_5",
    store,
  });
  assert.equal(rerollPackRes.verified, true);
  assert.equal(rerollPackRes.code, "FULFILLED");
  assert.equal(rerollPackRes.bonusDraftRerollsGranted, 5);
  assert.equal(rerollPackRes.alloyGranted, 0);
  assert.equal(store.getWallet("pilot-006").atomCores, 5750 - 2200 - 400);
  assert.equal(store.getWallet("pilot-006").bonusDraftRerolls, 5);

  // Purchase Alloy Reserve Pack (600 cores -> +1500 alloy)
  const alloyPackRes = await spendAtomCores({
    uid: "pilot-006",
    itemId: "pack_alloy_reserve_1500",
    store,
  });
  assert.equal(alloyPackRes.verified, true);
  assert.equal(alloyPackRes.code, "FULFILLED");
  assert.equal(alloyPackRes.alloyGranted, 1500);
  assert.equal(store.getWallet("pilot-006").atomCores, 5750 - 2200 - 400 - 600);

  // Unknown item ID rejected
  const invalidRes = await spendAtomCores({
    uid: "pilot-006",
    itemId: "unknown_pack_999",
    store,
  });
  assert.equal(invalidRes.verified, false);
  assert.equal(invalidRes.code, "INVALID_ITEM");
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
    ok: true,
    status: 200,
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
    method: "GET",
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
  const db = createOccFirestoreMock({
    "users/pilot-race-ssv/runs/run_concurrent_ssv": { debriefCores: 180 },
  });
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

test("verifyPlayPurchase rejects foreign, missing, empty, whitespace-padded, and non-string packageName without calling store or playApi", async () => {
  assert.equal(EXPECTED_PACKAGE_NAME, "com.aistudio.atomstrike.xrqvkn");

  const invalidPackageNames = [
    "com.other.unrelated.app",
    undefined,
    null,
    "",
    ` ${EXPECTED_PACKAGE_NAME} `,
    12345,
  ];

  for (const invalidPackageName of invalidPackageNames) {
    let storeReads = 0;
    let storeWrites = 0;
    let playApiCalls = 0;

    const store = {
      async getPurchaseReceipt() {
        storeReads += 1;
        return null;
      },
      async applyVerifiedPurchase() {
        storeWrites += 1;
        return {};
      },
    };
    const playApi = {
      async getProductPurchase() {
        playApiCalls += 1;
        return { purchaseState: 0, acknowledgementState: 0, orderId: "GPA.INERT-0001" };
      },
      async acknowledgeProductPurchase() {
        playApiCalls += 1;
      },
    };

    const verifyRes = await verifyPlayPurchase({
      uid: "pilot-test",
      packageName: invalidPackageName,
      productId: "atom_cores_13000",
      purchaseToken: "inert_token_marker",
      orderId: "GPA.INERT-0001",
      store,
      playApi,
    });

    assert.equal(verifyRes.verified, false);
    assert.equal(verifyRes.code, "INVALID_PACKAGE_NAME");
    assert.equal(playApiCalls, 0);
    assert.equal(storeReads, 0);
    assert.equal(storeWrites, 0);
  }
});

test("handlePlayRtdnNotification ignores payloads with foreign, missing, or whitespace-padded packageName", async () => {
  const store = createInMemoryFirestoreEmulator();
  const playApi = {
    async getProductPurchase() {
      return { purchaseState: 0, acknowledgementState: 1, orderId: "GPA.KEEP-001" };
    },
    async acknowledgeProductPurchase() {},
  };

  await verifyPlayPurchase({
    uid: "pilot-006",
    packageName: EXPECTED_PACKAGE_NAME,
    productId: "atom_vanguard_commander_bundle",
    purchaseToken: "tok_keep_bundle",
    store,
    playApi,
  });

  const invalidPayloads = [
    {
      packageName: "com.other.unrelated.app",
      voidedPurchaseNotification: { purchaseToken: "tok_keep_bundle", orderId: "GPA.KEEP-001" },
    },
    {
      voidedPurchaseNotification: { purchaseToken: "tok_keep_bundle", orderId: "GPA.KEEP-001" },
    },
    {
      packageName: ` ${EXPECTED_PACKAGE_NAME} `,
      voidedPurchaseNotification: { purchaseToken: "tok_keep_bundle", orderId: "GPA.KEEP-001" },
    },
  ];

  for (const payload of invalidPayloads) {
    const encoded = Buffer.from(JSON.stringify(payload), "utf8").toString("base64");
    const rtdnRes = await handlePlayRtdnNotification({ messageDataBase64: encoded, store });
    assert.equal(rtdnRes.handled, true);
    assert.equal(rtdnRes.action, "IGNORED_FOREIGN_PACKAGE");
  }

  // Existing verified entitlements must remain intact
  assert.equal(store.getWallet("pilot-006").atomCores, 4000);
  assert.equal(store.getEntitlements("pilot-006").removeAdsOwned, true);
  assert.deepEqual(store.getEntitlements("pilot-006").ownedSkins, ["ARCTIC_AEGIS"]);
});

test("catalogs are frozen null-prototype objects", () => {
  assert.equal(Object.getPrototypeOf(PRODUCT_CATALOG), null);
  assert.equal(Object.getPrototypeOf(SKIN_CORE_PRICES), null);
  assert.equal(Object.isFrozen(PRODUCT_CATALOG), true);
  assert.equal(Object.isFrozen(SKIN_CORE_PRICES), true);
});

test("spendAtomCoresForSkin rejects prototype property names and non-string keys without mutating wallet", async () => {
  const store = createInMemoryFirestoreEmulator();
  let spendCalls = 0;
  const guardedStore = {
    ...store,
    async spendCoresForSkin(args) {
      spendCalls += 1;
      return store.spendCoresForSkin(args);
    },
  };

  const invalidKeys = [
    "toString",
    "constructor",
    "valueOf",
    "__proto__",
    null,
    undefined,
    123,
    [],
    {},
    Object.create(null),
  ];

  for (const skinId of invalidKeys) {
    const res = await spendAtomCoresForSkin({
      uid: "pilot-proto-skin",
      skinId,
      store: guardedStore,
    });
    assert.equal(res.verified, false);
    assert.equal(res.code, "INVALID_SKIN");
  }

  assert.equal(spendCalls, 0);
  assert.deepEqual(store.getWallet("pilot-proto-skin"), { atomCores: 0, bonusDraftRerolls: 0 });
  assert.deepEqual(store.getEntitlements("pilot-proto-skin"), { removeAdsOwned: false, ownedSkins: [] });
});

test("verifyPlayPurchase rejects prototype property names and non-string productIds before Play API calls", async () => {
  const store = createInMemoryFirestoreEmulator();
  let playApiCalls = 0;
  const playApi = {
    async getProductPurchase() {
      playApiCalls += 1;
      return { purchaseState: 0, acknowledgementState: 1 };
    },
    async acknowledgeProductPurchase() {
      playApiCalls += 1;
    },
  };

  const invalidProductIds = [
    "toString",
    "constructor",
    "valueOf",
    "__proto__",
    null,
    undefined,
    42,
    ["atom_cores_1000"],
    {},
    Object.create(null),
  ];

  for (const productId of invalidProductIds) {
    const res = await verifyPlayPurchase({
      uid: "pilot-proto-product",
      packageName: "com.aistudio.atomstrike.xrqvkn",
      productId,
      purchaseToken: "tok_proto_guard",
      store,
      playApi,
    });
    assert.equal(res.verified, false);
    assert.equal(res.code, "INVALID_PRODUCT");
  }

  assert.equal(playApiCalls, 0);
  assert.deepEqual(store.getWallet("pilot-proto-product"), { atomCores: 0, bonusDraftRerolls: 0 });
  assert.deepEqual(store.getEntitlements("pilot-proto-product"), { removeAdsOwned: false, ownedSkins: [] });
});

test("handlePlayRtdnNotification ignores prototype productId on receipt without corrupting wallet to NaN", async () => {
  const store = createInMemoryFirestoreEmulator();
  const playApi = {
    async getProductPurchase() {
      return { purchaseState: 0, acknowledgementState: 1, orderId: "GPA.VALID-1" };
    },
    async acknowledgeProductPurchase() {},
  };

  await verifyPlayPurchase({
    uid: "pilot-rtdn-proto",
    packageName: "com.aistudio.atomstrike.xrqvkn",
    productId: "atom_cores_1000",
    purchaseToken: "tok_seed_balance",
    store,
    playApi,
  });

  const protoReceiptStore = {
    ...store,
    async getPurchaseReceipt() {
      return { uid: "pilot-rtdn-proto", productId: "toString", status: "VERIFIED" };
    },
  };

  const rtdnPayload = Buffer.from(
    JSON.stringify({
      packageName: "com.aistudio.atomstrike.xrqvkn",
      voidedPurchaseNotification: {
        purchaseToken: "tok_corrupted_product_id",
        orderId: "GPA.PROTO-1",
      },
    }),
    "utf8"
  ).toString("base64");

  const res = await handlePlayRtdnNotification({ messageDataBase64: rtdnPayload, store: protoReceiptStore });
  assert.equal(res.handled, true);
  assert.equal(res.action, "REVOKED");
  assert.equal(Number.isFinite(res.wallet.atomCores), true);
  assert.equal(res.wallet.atomCores, 1000);
});

function createSignedAdmobSsvFixtureFromParams({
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
    const fixture = createSignedAdmobSsvFixtureFromParams({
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
  const fixture = createSignedAdmobSsvFixtureFromParams();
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
  store.seedServerRun("pilot-006", "run_42", { debriefCores: 180 });
  const fixture = createSignedAdmobSsvFixtureFromParams({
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
        ok: true,
        status: 200,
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
        method: "GET",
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
        method: "GET",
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
        method: "GET",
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
  placement = "bonus_draft_reroll",
}) {
  const customData = JSON.stringify({
    placement,
    runId: "run_http",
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

test("spendAtomCoresForItem deducts cores and grants Alloy Supply Crate and Draft Reroll Pack", async () => {
  const store = createInMemoryFirestoreEmulator();
  const playApi = {
    async getProductPurchase() {
      return { purchaseState: 0, acknowledgementState: 1 };
    },
    async acknowledgeProductPurchase() {},
  };

  await verifyPlayPurchase({
    uid: "pilot-006",
    packageName: "com.aistudio.atomstrike.xrqvkn",
    productId: "atom_cores_1000",
    purchaseToken: "tok_cores_1000_items",
    store,
    playApi,
  });

  const alloyCrate = await spendAtomCoresForItem({
    uid: "pilot-006",
    itemId: "atom_alloy_crate_500",
    store,
  });
  assert.equal(alloyCrate.verified, true);
  assert.equal(alloyCrate.alloyGranted, 500);
  assert.equal(store.getWallet("pilot-006").atomCores, 600);

  const rerollPack = await spendAtomCoresForItem({
    uid: "pilot-006",
    itemId: "atom_draft_reroll_pack_5",
    store,
  });
  assert.equal(rerollPack.verified, true);
  assert.equal(rerollPack.bonusRerollsGranted, 5);
  assert.equal(store.getWallet("pilot-006").atomCores, 300);
  assert.equal(store.getWallet("pilot-006").bonusDraftRerolls, 5);

  const tooExpensive = await spendAtomCoresForItem({
    uid: "pilot-006",
    itemId: "atom_alloy_crate_1500",
    store,
  });
  assert.equal(tooExpensive.verified, false);
  assert.equal(tooExpensive.code, "INSUFFICIENT_CORES");
});
