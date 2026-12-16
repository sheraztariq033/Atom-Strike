"use strict";

const crypto = require("crypto");

/**
 * Authoritative server-side SKU catalog.
 * Client requests never dictate granted Atom Cores, skins, or Remove Ads flags.
 */
const PRODUCT_CATALOG = Object.freeze({
  atom_vanguard_commander_bundle: {
    atomCores: 4000,
    skinId: "ARCTIC_AEGIS",
    removeAds: true,
    bonusDraftRerolls: 0,
    consumable: false,
  },
  atom_starter_kit: {
    atomCores: 1200,
    skinId: null,
    removeAds: false,
    bonusDraftRerolls: 3,
    consumable: true,
  },
  atom_remove_ads_pass: {
    atomCores: 0,
    skinId: null,
    removeAds: true,
    bonusDraftRerolls: 0,
    consumable: false,
  },
  atom_elite_armor_crate: {
    atomCores: 2500,
    skinId: "OBSIDIAN_STEALTH",
    removeAds: false,
    bonusDraftRerolls: 0,
    consumable: false,
  },
  atom_cores_1000: {
    atomCores: 1000,
    skinId: null,
    removeAds: false,
    bonusDraftRerolls: 0,
    consumable: true,
  },
  atom_cores_5750: {
    atomCores: 5750,
    skinId: null,
    removeAds: false,
    bonusDraftRerolls: 0,
    consumable: true,
  },
  atom_cores_13000: {
    atomCores: 13000,
    skinId: null,
    removeAds: false,
    bonusDraftRerolls: 0,
    consumable: true,
  },
});

const SKIN_CORE_PRICES = Object.freeze({
  ARCTIC_AEGIS: 1200,
  SOLAR_TITAN: 1800,
  OBSIDIAN_STEALTH: 2400,
});

/**
 * Authoritative server-side rewarded ad placement catalog.
 * Client SSV custom_data never dictates granted Atom Cores.
 */
const AD_REWARD_CATALOG = Object.freeze({
  double_debrief_cores: Object.freeze({
    requiresRunId: true,
    defaultCores: 50,
    maxCoresPerClaim: 250,
    maxDailyClaims: 10,
    maxDailyCores: 1500,
  }),
  bonus_draft_reroll: Object.freeze({
    requiresRunId: false,
    defaultCores: 0,
    maxCoresPerClaim: 0,
    maxDailyClaims: 20,
    maxDailyCores: 0,
  }),
  second_wind_revive: Object.freeze({
    requiresRunId: false,
    defaultCores: 0,
    maxCoresPerClaim: 0,
    maxDailyClaims: 20,
    maxDailyCores: 0,
  }),
});

const RUN_ID_PATTERN = /^[A-Za-z0-9._-]{1,128}$/;

function isValidRunId(runId) {
  return typeof runId === "string" && RUN_ID_PATTERN.test(runId);
}

function getUtcDateKey(nowMs) {
  return new Date(nowMs).toISOString().slice(0, 10);
}

/**
 * Derives Atom Cores to grant strictly from a verified server run record and
 * the frozen AD_REWARD_CATALOG. Never trusts client-supplied custom_data amounts.
 */
function computeServerDebriefCores(runRecord, placementConfig) {
  if (!placementConfig || placementConfig.maxCoresPerClaim <= 0) {
    return 0;
  }
  if (!runRecord || typeof runRecord !== "object") {
    return 0;
  }
  if (runRecord.debriefCores === undefined || runRecord.debriefCores === null) {
    return Math.min(Math.max(0, Math.floor(placementConfig.defaultCores)), placementConfig.maxCoresPerClaim);
  }
  const parsed = Number(runRecord.debriefCores);
  if (!Number.isFinite(parsed) || parsed <= 0) {
    return 0;
  }
  return Math.min(Math.floor(parsed), placementConfig.maxCoresPerClaim);
}

function hashPurchaseToken(purchaseToken) {
  return crypto.createHash("sha256").update(String(purchaseToken)).digest("hex");
}

/**
 * Verifies a Google Play Billing v7 purchase token via the Play Developer API,
 * checks idempotency against Firestore, acknowledges the purchase server-side,
 * and atomically updates the user's wallet and entitlements.
 */
async function verifyPlayPurchase({
  uid,
  packageName,
  productId,
  purchaseToken,
  orderId,
  store,
  playApi,
  nowMs = Date.now(),
}) {
  if (!uid) {
    return { verified: false, code: "UNAUTHENTICATED", reason: "Authenticated Firebase user required." };
  }
  const sku = PRODUCT_CATALOG[productId];
  if (!sku) {
    return { verified: false, code: "INVALID_PRODUCT", reason: `Unknown productId: ${productId}` };
  }
  if (!purchaseToken || typeof purchaseToken !== "string") {
    return { verified: false, code: "INVALID_TOKEN", reason: "Missing purchaseToken." };
  }

  const tokenHash = hashPurchaseToken(purchaseToken);
  const existing = await store.getPurchaseReceipt(tokenHash);
  if (existing) {
    if (existing.status === "REFUNDED" || existing.status === "VOIDED") {
      return {
        verified: false,
        code: "REFUNDED_TOKEN",
        reason: "This purchase has been refunded or voided and cannot be re-claimed.",
      };
    }
    return {
      verified: false,
      code: "DUPLICATE_TOKEN",
      reason: "Purchase token has already been verified and fulfilled.",
    };
  }

  const playReceipt = await playApi.getProductPurchase({
    packageName,
    productId,
    purchaseToken,
  });

  // Google Play purchaseState: 0 = Purchased, 1 = Canceled, 2 = Pending
  if (!playReceipt || playReceipt.purchaseState !== 0) {
    return {
      verified: false,
      code: "PURCHASE_NOT_COMPLETED",
      reason: `Google Play purchase state is not purchased (${playReceipt ? playReceipt.purchaseState : "null"}).`,
    };
  }

  // Acknowledge server-side if not already acknowledged
  if (playReceipt.acknowledgementState !== 1) {
    await playApi.acknowledgeProductPurchase({
      packageName,
      productId,
      purchaseToken,
    });
  }

  const result = await store.applyVerifiedPurchase({
    uid,
    tokenHash,
    productId,
    orderId: orderId || playReceipt.orderId || "",
    sku,
    nowMs,
  });

  return {
    verified: true,
    code: "VERIFIED",
    message: "Purchase verified on server, acknowledged, and synced.",
    wallet: result.wallet,
    entitlements: result.entitlements,
  };
}

/**
 * Handles Google Play Real-Time Developer Notifications (RTDN) for refunded or
 * voided one-time purchases, revoking entitlements and deducting granted cores.
 */
async function handlePlayRtdnNotification({ messageDataBase64, store, nowMs = Date.now() }) {
  if (!messageDataBase64) {
    return { handled: false, reason: "Missing Pub/Sub data payload." };
  }
  const decoded = JSON.parse(Buffer.from(messageDataBase64, "base64").toString("utf8"));
  const voided = decoded.voidedPurchaseNotification;
  const oneTime = decoded.oneTimeProductNotification;

  // notificationType === 2 is ONE_TIME_PRODUCT_CANCELED in Google Play RTDN
  const isRevocation = Boolean(voided) || (oneTime && oneTime.notificationType === 2);
  if (!isRevocation) {
    return { handled: true, action: "IGNORED_NON_REVOCATION" };
  }

  const purchaseToken = (voided && voided.purchaseToken) || (oneTime && oneTime.purchaseToken);
  if (!purchaseToken) {
    return { handled: false, reason: "RTDN payload missing purchaseToken." };
  }

  const tokenHash = hashPurchaseToken(purchaseToken);
  const receipt = await store.getPurchaseReceipt(tokenHash);
  if (!receipt) {
    return { handled: true, action: "UNKNOWN_RECEIPT" };
  }
  if (receipt.status === "REFUNDED") {
    return { handled: true, action: "ALREADY_REFUNDED" };
  }

  const sku = PRODUCT_CATALOG[receipt.productId];
  const revoked = await store.revokeRefundedPurchase({
    uid: receipt.uid,
    tokenHash,
    sku,
    nowMs,
  });

  return {
    handled: true,
    action: "REVOKED",
    uid: receipt.uid,
    productId: receipt.productId,
    wallet: revoked.wallet,
    entitlements: revoked.entitlements,
  };
}

/**
 * Verifies an AdMob Server-Side Verification (SSV) callback signature and grants
 * the verified reward idempotently by transaction_id.
 */
async function handleAdmobSsvCallback({
  rawQueryString,
  query,
  publicKeyPem,
  store,
  nowMs = Date.now(),
}) {
  const { signature, key_id: keyId, transaction_id: txId, user_id: uid, custom_data: customDataRaw } = query || {};
  if (!signature || !keyId || !txId || !uid) {
    return { verified: false, code: "MISSING_PARAMETERS", reason: "Missing required AdMob SSV parameters." };
  }
  if (!publicKeyPem) {
    return { verified: false, code: "UNKNOWN_KEY_ID", reason: `No AdMob public key found for key_id=${keyId}` };
  }

  const sigIndex = rawQueryString.indexOf("&signature=");
  if (sigIndex <= 0) {
    return { verified: false, code: "MALFORMED_QUERY", reason: "Signature parameter missing from query string." };
  }
  const signedContent = rawQueryString.slice(0, sigIndex);
  const signatureBytes = Buffer.from(signature.replace(/-/g, "+").replace(/_/g, "/"), "base64");

  const verifier = crypto.createVerify("SHA256");
  verifier.update(signedContent);
  verifier.end();
  const isValidSig = verifier.verify(publicKeyPem, signatureBytes);
  if (!isValidSig) {
    return { verified: false, code: "INVALID_SIGNATURE", reason: "AdMob SSV ECDSA signature check failed." };
  }

  if (typeof txId !== "string" || txId.trim().length === 0 || txId.includes("/")) {
    return { verified: false, code: "INVALID_TRANSACTION_ID", coresAwarded: 0, reason: "Invalid transaction_id." };
  }

  let customData = {};
  if (customDataRaw) {
    try {
      const parsed = JSON.parse(customDataRaw);
      if (parsed && typeof parsed === "object" && !Array.isArray(parsed)) {
        customData = parsed;
      }
    } catch (_) {
      customData = {};
    }
  }

  const placement = typeof customData.placement === "string" ? customData.placement : "";
  const placementConfig = AD_REWARD_CATALOG[placement];
  if (!placementConfig) {
    return {
      verified: false,
      code: "INVALID_PLACEMENT",
      coresAwarded: 0,
      reason: `Unknown or unsupported rewarded placement: ${placement || "missing"}`,
    };
  }

  const runId = typeof customData.runId === "string" ? customData.runId.trim() : "";
  if (placementConfig.requiresRunId && !isValidRunId(runId)) {
    return {
      verified: false,
      code: "INVALID_RUN_ID",
      coresAwarded: 0,
      reason: "A valid non-empty runId is required for double_debrief_cores.",
    };
  }

  const utcDateKey = getUtcDateKey(nowMs);
  const outcome = await store.recordVerifiedAdReward({
    uid,
    txId,
    placement,
    runId,
    placementConfig,
    utcDateKey,
    nowMs,
  });

  if (outcome.status === "DUPLICATE_TRANSACTION") {
    return {
      verified: true,
      code: "DUPLICATE_TRANSACTION",
      coresAwarded: 0,
      message: "SSV transaction already processed.",
    };
  }
  if (outcome.status === "DUPLICATE_RUN_CLAIM") {
    return {
      verified: false,
      code: "DUPLICATE_RUN_CLAIM",
      coresAwarded: 0,
      reason: outcome.reason || "Reward has already been claimed for this run.",
    };
  }
  if (outcome.status === "RUN_NOT_FOUND") {
    return {
      verified: false,
      code: "RUN_NOT_FOUND",
      coresAwarded: 0,
      reason: outcome.reason || "No verified server run record exists for this runId.",
    };
  }
  if (outcome.status === "DAILY_CAP_EXCEEDED") {
    return {
      verified: false,
      code: "DAILY_CAP_EXCEEDED",
      coresAwarded: 0,
      reason: outcome.reason || "Daily rewarded ad limit exceeded.",
    };
  }

  return {
    verified: true,
    code: "REWARD_GRANTED",
    placement,
    coresAwarded: outcome.coresAwarded,
    wallet: outcome.wallet,
  };
}

/**
 * Atomically spends Atom Cores on the server to unlock a Silo Skin entitlement.
 */
async function spendAtomCoresForSkin({ uid, skinId, store, nowMs = Date.now() }) {
  if (!uid) {
    return { verified: false, code: "UNAUTHENTICATED", reason: "Authentication required." };
  }
  const cost = SKIN_CORE_PRICES[skinId];
  if (!cost) {
    return { verified: false, code: "INVALID_SKIN", reason: `Unknown skinId: ${skinId}` };
  }
  return store.spendCoresForSkin({ uid, skinId, cost, nowMs });
}

module.exports = {
  PRODUCT_CATALOG,
  SKIN_CORE_PRICES,
  AD_REWARD_CATALOG,
  isValidRunId,
  computeServerDebriefCores,
  hashPurchaseToken,
  verifyPlayPurchase,
  handlePlayRtdnNotification,
  handleAdmobSsvCallback,
  spendAtomCoresForSkin,
};
