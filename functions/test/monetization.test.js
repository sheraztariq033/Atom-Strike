"use strict";

const test = require("node:test");
const assert = require("node:assert/strict");
const crypto = require("node:crypto");
const {
  AD_REWARD_CATALOG,
  computeServerDebriefCores,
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
  const adRunClaims = new Map();
  const adDailyCaps = new Map();
  const serverRuns = new Map();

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

test("handleAdmobSsvCallback enforces server daily reward cap and allows non-currency placements", async () => {
  const store = createInMemoryFirestoreEmulator();
  const { publicKey, privateKey } = crypto.generateKeyPairSync("ec", { namedCurve: "prime256v1" });
  const publicKeyPem = publicKey.export({ type: "spki", format: "pem" });
  const day1Ms = Date.UTC(2026, 5, 1, 12, 0, 0);

  // maxDailyCores = 1500, maxCoresPerClaim = 250 -> 6 claims of 250 hit 1500; 7th is rejected
  for (let i = 1; i <= 7; i += 1) {
    const runId = `run_cap_${i}`;
    store.seedServerRun("pilot-cap", runId, { debriefCores: 999 }); // clamped to maxCoresPerClaim (250)
    const req = buildSignedSsvRequest({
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

  // Non-currency placements continue working without a server run record and grant 0 cores
  for (const placement of ["bonus_draft_reroll", "second_wind_revive"]) {
    const req = buildSignedSsvRequest({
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
  assert.equal(store.getWallet("pilot-cap").atomCores, 1500);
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
