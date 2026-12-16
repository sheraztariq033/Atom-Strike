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
 * Extracts the full raw query string after the first '?' so a second '?'
 * in the URL cannot truncate trailing query parameters.
 */
function extractRawQueryString(originalUrl) {
  if (typeof originalUrl !== "string") {
    return "";
  }
  const qIndex = originalUrl.indexOf("?");
  return qIndex >= 0 ? originalUrl.slice(qIndex + 1) : "";
}

/**
 * Splits a raw AdMob SSV query string at '&signature=' and strictly validates
 * that the trailing suffix contains only single 'signature' and 'key_id' parameters.
 */
function parseAdmobSsvQuery(rawQueryString) {
  if (typeof rawQueryString !== "string" || !rawQueryString) {
    return {
      ok: false,
      code: "MALFORMED_QUERY",
      reason: "Missing or non-string AdMob SSV query string.",
    };
  }

  const sigMarker = "&signature=";
  const sigIndex = rawQueryString.indexOf(sigMarker);
  if (sigIndex <= 0 || sigIndex !== rawQueryString.lastIndexOf(sigMarker)) {
    return {
      ok: false,
      code: "MALFORMED_QUERY",
      reason: "Signature parameter missing or duplicated in query string.",
    };
  }

  const signedContent = rawQueryString.slice(0, sigIndex);
  const trailingQuery = rawQueryString.slice(sigIndex + 1);
  if (trailingQuery.includes("?")) {
    return {
      ok: false,
      code: "MALFORMED_QUERY",
      reason: "Unexpected '?' in trailing AdMob SSV query string.",
    };
  }

  const trailingSegments = trailingQuery.split("&");
  if (trailingSegments.length !== 2 || !trailingSegments.every((seg) => seg.includes("="))) {
    return {
      ok: false,
      code: "MALFORMED_QUERY",
      reason: "Trailing query after signature must contain only signature and key_id.",
    };
  }

  const trailingParams = new URLSearchParams(trailingQuery);
  const trailingEntries = Array.from(trailingParams.entries());
  if (
    trailingEntries.length !== 2 ||
    trailingEntries[0][0] !== "signature" ||
    trailingEntries[1][0] !== "key_id"
  ) {
    return {
      ok: false,
      code: "MALFORMED_QUERY",
      reason: "Trailing query must contain exactly signature followed by key_id.",
    };
  }

  const signature = trailingEntries[0][1];
  const keyId = trailingEntries[1][1];
  if (typeof signature !== "string" || !signature || typeof keyId !== "string" || !keyId) {
    return {
      ok: false,
      code: "MISSING_PARAMETERS",
      reason: "Missing required AdMob SSV signature or key_id.",
    };
  }
  if (!/^[A-Za-z0-9_-]+$/.test(keyId)) {
    return {
      ok: false,
      code: "MALFORMED_QUERY",
      reason: "Invalid AdMob SSV key_id format.",
    };
  }

  return {
    ok: true,
    signedContent,
    signature,
    keyId,
  };
}

/**
 * Verifies an AdMob Server-Side Verification (SSV) callback signature and grants
 * the verified reward idempotently by transaction_id.
 */
async function handleAdmobSsvCallback({
  rawQueryString,
  query, // Ignored; kept for backward compatibility with callers. All fields are parsed from rawQueryString.
  publicKeyPem,
  store,
  nowMs = Date.now(),
}) {
  void query;
  const parsed = parseAdmobSsvQuery(rawQueryString);
  if (!parsed.ok) {
    return { verified: false, code: parsed.code, reason: parsed.reason };
  }

  const { signedContent, signature, keyId } = parsed;
  if (!publicKeyPem) {
    return { verified: false, code: "UNKNOWN_KEY_ID", reason: `No AdMob public key found for key_id=${keyId}` };
  }

  const signatureBytes = Buffer.from(signature.replace(/-/g, "+").replace(/_/g, "/"), "base64");

  let isValidSig = false;
  try {
    const verifier = crypto.createVerify("SHA256");
    verifier.update(signedContent);
    verifier.end();
    isValidSig = verifier.verify(publicKeyPem, signatureBytes);
  } catch (_) {
    isValidSig = false;
  }
  if (!isValidSig) {
    return { verified: false, code: "INVALID_SIGNATURE", reason: "AdMob SSV ECDSA signature check failed." };
  }

  const signedParams = new URLSearchParams(signedContent);
  const seenKeys = new Set();
  for (const [key] of signedParams.entries()) {
    if (key === "signature" || key === "key_id") {
      return {
        verified: false,
        code: "MALFORMED_QUERY",
        reason: `Unexpected ${key} parameter in signed AdMob SSV content.`,
      };
    }
    if (seenKeys.has(key)) {
      return {
        verified: false,
        code: "DUPLICATE_PARAMETER",
        reason: `Duplicate AdMob SSV parameter: ${key}`,
      };
    }
    seenKeys.add(key);
  }

  const txId = signedParams.get("transaction_id");
  const uid = signedParams.get("user_id");
  const customDataRaw = signedParams.get("custom_data");
  if (!txId || !uid) {
    return { verified: false, code: "MISSING_PARAMETERS", reason: "Missing required AdMob SSV parameters." };
  }

  const alreadyProcessed = await store.hasAdRewardTransaction(uid, txId);
  if (alreadyProcessed) {
    return { verified: true, code: "DUPLICATE_TRANSACTION", message: "SSV transaction already processed." };
  }

  let customData = {};
  if (customDataRaw) {
    try {
      customData = JSON.parse(customDataRaw);
    } catch (_) {
      customData = {};
    }
  }

  const placement = customData.placement || "unknown";
  const baseDebriefCores = Number(customData.baseDebriefCores) || 0;
  const coresToGrant = placement === "double_debrief_cores" ? Math.max(0, Math.min(baseDebriefCores, 2500)) : 0;

  const updated = await store.recordVerifiedAdReward({
    uid,
    txId,
    placement,
    runId: customData.runId || "",
    coresToGrant,
    nowMs,
  });

  return {
    verified: true,
    code: "REWARD_GRANTED",
    placement,
    coresAwarded: coresToGrant,
    wallet: updated.wallet,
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
  hashPurchaseToken,
  extractRawQueryString,
  parseAdmobSsvQuery,
  verifyPlayPurchase,
  handlePlayRtdnNotification,
  handleAdmobSsvCallback,
  spendAtomCoresForSkin,
};
