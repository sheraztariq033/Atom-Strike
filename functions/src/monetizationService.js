"use strict";

const crypto = require("crypto");

/**
 * Authoritative Android application ID (matches app/build.gradle.kts).
 * All Google Play purchase verifications and RTDN notifications are pinned to this package.
 */
const EXPECTED_PACKAGE_NAME = "com.aistudio.atomstrike.xrqvkn";

/**
 * Authoritative server-side SKU catalog.
 * Client requests never dictate granted Atom Cores, skins, or Remove Ads flags.
 */
const PRODUCT_CATALOG = Object.freeze(
  Object.assign(Object.create(null), {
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
  })
);

const SKIN_CORE_PRICES = Object.freeze(
  Object.assign(Object.create(null), {
    ARCTIC_AEGIS: 1200,
    SOLAR_TITAN: 1800,
    OBSIDIAN_STEALTH: 2400,
    EMERALD_VECTOR: 2200,
    CRIMSON_STRIKE: 2800,
  })
);

const TACTICAL_PACK_CATALOG = Object.freeze(
  Object.assign(Object.create(null), {
    pack_tactical_rerolls_5: {
      cost: 400,
      bonusDraftRerolls: 5,
      alloyGranted: 0,
    },
    pack_alloy_reserve_1500: {
      cost: 600,
      bonusDraftRerolls: 0,
      alloyGranted: 1500,
    },
    atom_alloy_crate_500: {
      cost: 400,
      bonusDraftRerolls: 0,
      alloyGranted: 500,
    },
    atom_alloy_crate_1500: {
      cost: 1000,
      bonusDraftRerolls: 0,
      alloyGranted: 1500,
    },
    atom_draft_reroll_pack_5: {
      cost: 300,
      bonusDraftRerolls: 5,
      alloyGranted: 0,
    },
  })
);

/**
 * Authoritative server-side rewarded ad placement catalog.
 * Client SSV custom_data never dictates granted Atom Cores.
 */
const AD_REWARD_CATALOG = Object.freeze(
  Object.assign(Object.create(null), {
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
  })
);

const RUN_ID_PATTERN = /^[A-Za-z0-9._-]{1,128}$/;

function isValidRunId(runId) {
  return typeof runId === "string" && RUN_ID_PATTERN.test(runId) && runId !== "." && !runId.includes("..");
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

function getCatalogSku(productId) {
  if (typeof productId !== "string" || !Object.hasOwn(PRODUCT_CATALOG, productId)) {
    return null;
  }
  return PRODUCT_CATALOG[productId];
}

function getSkinCorePrice(skinId) {
  if (typeof skinId !== "string" || !Object.hasOwn(SKIN_CORE_PRICES, skinId)) {
    return null;
  }
  return SKIN_CORE_PRICES[skinId];
}

const ATOM_CORE_ITEM_CATALOG = Object.freeze(
  Object.assign(Object.create(null), {
    ARCTIC_AEGIS: { cost: 1200, skinId: "ARCTIC_AEGIS", alloyGranted: 0, bonusDraftRerolls: 0 },
    SOLAR_TITAN: { cost: 1800, skinId: "SOLAR_TITAN", alloyGranted: 0, bonusDraftRerolls: 0 },
    OBSIDIAN_STEALTH: { cost: 2400, skinId: "OBSIDIAN_STEALTH", alloyGranted: 0, bonusDraftRerolls: 0 },
    EMERALD_VECTOR: { cost: 2200, skinId: "EMERALD_VECTOR", alloyGranted: 0, bonusDraftRerolls: 0 },
    CRIMSON_STRIKE: { cost: 2800, skinId: "CRIMSON_STRIKE", alloyGranted: 0, bonusDraftRerolls: 0 },
    atom_alloy_crate_500: { cost: 400, skinId: null, alloyGranted: 500, bonusDraftRerolls: 0 },
    atom_alloy_crate_1500: { cost: 1000, skinId: null, alloyGranted: 1500, bonusDraftRerolls: 0 },
    atom_draft_reroll_pack_5: { cost: 300, skinId: null, alloyGranted: 0, bonusDraftRerolls: 5 },
    pack_tactical_rerolls_5: { cost: 400, skinId: null, alloyGranted: 0, bonusDraftRerolls: 5 },
    pack_alloy_reserve_1500: { cost: 600, skinId: null, alloyGranted: 1500, bonusDraftRerolls: 0 },
  })
);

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
  isRestore = false,
  nowMs = Date.now(),
}) {
  if (!uid) {
    return { verified: false, code: "UNAUTHENTICATED", reason: "Authenticated Firebase user required." };
  }
  if (packageName !== EXPECTED_PACKAGE_NAME) {
    return {
      verified: false,
      code: "INVALID_PACKAGE_NAME",
      reason: "Package name does not match the authoritative application ID.",
    };
  }
  const sku = getCatalogSku(productId);
  if (!sku) {
    const reason = typeof productId === "string" ? `Unknown productId: ${productId}` : "Invalid productId.";
    return { verified: false, code: "INVALID_PRODUCT", reason };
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
        consumable: Boolean(sku.consumable),
        reason: "This purchase has been refunded or voided and cannot be re-claimed.",
      };
    }
    if (isRestore && existing.uid === uid) {
      const current = await store.getWalletAndEntitlements(uid);
      return {
        verified: true,
        code: "ALREADY_OWNED_SYNCED",
        consumable: Boolean(sku.consumable),
        message: "Purchase already verified and synced to your Pilot Account.",
        wallet: current.wallet,
        entitlements: current.entitlements,
      };
    }
    return {
      verified: false,
      code: "DUPLICATE_TOKEN",
      consumable: Boolean(sku.consumable),
      reason: "Purchase token has already been verified and fulfilled.",
    };
  }

  const playReceipt = await playApi.getProductPurchase({
    packageName: EXPECTED_PACKAGE_NAME,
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
      packageName: EXPECTED_PACKAGE_NAME,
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

  if (result && result.code === "REFUNDED_TOKEN") {
    return {
      verified: false,
      code: "REFUNDED_TOKEN",
      reason: result.reason || "This purchase has been refunded or voided and cannot be re-claimed.",
    };
  }
  if (result && result.code === "DUPLICATE_TOKEN") {
    return {
      verified: false,
      code: "DUPLICATE_TOKEN",
      reason: result.reason || "Purchase token has already been verified and fulfilled.",
    };
  }

  return {
    verified: true,
    code: "VERIFIED",
    consumable: Boolean(sku.consumable),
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
  if (!decoded || decoded.packageName !== EXPECTED_PACKAGE_NAME) {
    return { handled: true, action: "IGNORED_FOREIGN_PACKAGE" };
  }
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

  const sku = getCatalogSku(receipt.productId);
  const revoked = await store.revokeRefundedPurchase({
    uid: receipt.uid,
    tokenHash,
    sku,
    nowMs,
  });

  if (revoked && (revoked.action === "UNKNOWN_RECEIPT" || revoked.action === "ALREADY_REFUNDED")) {
    return { handled: true, action: revoked.action };
  }

  return {
    handled: true,
    action: "REVOKED",
    uid: receipt.uid,
    productId: receipt.productId,
    wallet: revoked.wallet,
    entitlements: revoked.entitlements,
  };
}

const FIRESTORE_DOC_ID_PATTERN = /^[A-Za-z0-9_.:-]{1,128}$/;

/**
 * Validates that a value is a safe, single-segment Firestore document ID.
 * Allows Firebase Auth UIDs and AdMob SSV transaction IDs (including '.' and ':')
 * while strictly forbidding non-strings, oversized values, path separators ('/', '\'),
 * single '.', any '..', leading/trailing '__', whitespace, and control characters.
 */
function isValidFirestoreDocId(value) {
  if (typeof value !== "string") {
    return false;
  }
  if (!FIRESTORE_DOC_ID_PATTERN.test(value)) {
    return false;
  }
  if (value === "." || value.includes("..")) {
    return false;
  }
  if (value.startsWith("__") || value.endsWith("__")) {
    return false;
  }
  return true;
}

/**
 * Validates and normalizes an Express req.query object so that every parameter
 * is a single string value (rejecting duplicate query parameters parsed as arrays
 * or nested objects).
 */
function normalizeSsvQuery(query) {
  if (!query || typeof query !== "object" || Array.isArray(query)) {
    return { valid: false, reason: "Invalid AdMob SSV query parameters." };
  }
  const normalized = {};
  for (const [key, value] of Object.entries(query)) {
    if (typeof value !== "string") {
      return {
        valid: false,
        reason: `AdMob SSV parameter '${key}' must be a single string value.`,
      };
    }
    normalized[key] = value;
  }
  return { valid: true, query: normalized };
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
  if (query && typeof query === "object") {
    const normalized = normalizeSsvQuery(query);
    if (!normalized.valid) {
      return {
        verified: false,
        code: "INVALID_PARAMETERS",
        reason: normalized.reason,
      };
    }
  }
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
  if (!isValidFirestoreDocId(uid)) {
    return { verified: false, code: "INVALID_PARAMETERS", reason: "Invalid AdMob SSV user_id." };
  }
  if (!isValidFirestoreDocId(txId)) {
    return { verified: false, code: "INVALID_PARAMETERS", reason: "Invalid AdMob SSV transaction_id." };
  }

  let customData = {};
  if (customDataRaw) {
    try {
      const parsedCustom = JSON.parse(customDataRaw);
      if (parsedCustom && typeof parsedCustom === "object" && !Array.isArray(parsedCustom)) {
        customData = parsedCustom;
      }
    } catch (_) {
      customData = {};
    }
  }

  const placement = typeof customData.placement === "string" ? customData.placement : "";
  const placementConfig = Object.hasOwn(AD_REWARD_CATALOG, placement) ? AD_REWARD_CATALOG[placement] : null;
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

  const status = (outcome && (outcome.status || outcome.code)) || "REWARD_GRANTED";
  if (status === "DUPLICATE_TRANSACTION") {
    return {
      verified: true,
      code: "DUPLICATE_TRANSACTION",
      coresAwarded: 0,
      message: (outcome && outcome.message) || "SSV transaction already processed.",
    };
  }
  if (status === "DUPLICATE_RUN_CLAIM") {
    return {
      verified: false,
      code: "DUPLICATE_RUN_CLAIM",
      coresAwarded: 0,
      reason: (outcome && outcome.reason) || "Reward has already been claimed for this run.",
    };
  }
  if (status === "RUN_NOT_FOUND") {
    return {
      verified: false,
      code: "RUN_NOT_FOUND",
      coresAwarded: 0,
      reason: (outcome && outcome.reason) || "No verified server run record exists for this runId.",
    };
  }
  if (status === "DAILY_CAP_EXCEEDED") {
    return {
      verified: false,
      code: "DAILY_CAP_EXCEEDED",
      coresAwarded: 0,
      reason: (outcome && outcome.reason) || "Daily rewarded ad limit exceeded.",
    };
  }

  return {
    verified: true,
    code: "REWARD_GRANTED",
    placement,
    coresAwarded: outcome ? outcome.coresAwarded : 0,
    wallet: outcome ? outcome.wallet : undefined,
  };
}

const MAX_DEBRIEF_CORES = 2500;
const MAX_DEBRIEF_BONUS_CORES = MAX_DEBRIEF_CORES;
const MAX_REASONABLE_WAVE = 500;
const MAX_REASONABLE_KILLS = 50000;
const MAX_REASONABLE_BOSSES = 200;

function computeDebriefAtomCores({ wave, kills, bossesDefeated }) {
  if (wave <= 0 && kills <= 0 && bossesDefeated <= 0) {
    return 0;
  }
  const waveBonus = wave * 25;
  const killBonus = kills * 2;
  const bossBonus = bossesDefeated * 60;
  const raw = Math.max(25, waveBonus + killBonus + bossBonus);
  return Math.min(raw, MAX_DEBRIEF_CORES);
}

/**
 * Validates run debrief telemetry against the server-side debrief formula cap,
 * enforces runId idempotency in users/{uid}/run_rewards/{runId}, and credits wallet.atomCores.
 */
async function claimRunDebriefCores({
  uid,
  runId,
  wave,
  kills,
  bossesDefeated,
  store,
  nowMs = Date.now(),
}) {
  if (!uid) {
    return { verified: false, code: "UNAUTHENTICATED", reason: "Authentication required." };
  }
  if (!runId || typeof runId !== "string" || runId.trim().length === 0 || runId.length > 128) {
    return { verified: false, code: "INVALID_RUN_ID", reason: "A valid runId is required." };
  }
  const normalizedRunId = runId.trim();
  const parsedWave = Number(wave);
  const parsedKills = Number(kills);
  const parsedBosses = Number(bossesDefeated);

  if (
    !Number.isInteger(parsedWave) ||
    !Number.isInteger(parsedKills) ||
    !Number.isInteger(parsedBosses) ||
    parsedWave < 0 ||
    parsedKills < 0 ||
    parsedBosses < 0 ||
    parsedWave > MAX_REASONABLE_WAVE ||
    parsedKills > MAX_REASONABLE_KILLS ||
    parsedBosses > MAX_REASONABLE_BOSSES
  ) {
    return {
      verified: false,
      code: "INVALID_RUN_STATS",
      reason: "Run telemetry values are out of valid bounds.",
    };
  }

  const coresToGrant = computeDebriefAtomCores({
    wave: parsedWave,
    kills: parsedKills,
    bossesDefeated: parsedBosses,
  });
  if (coresToGrant <= 0) {
    return { verified: false, code: "NO_CORES_EARNED", reason: "No debrief Atom Cores earned for this run." };
  }

  return store.claimRunDebriefCores({
    uid,
    runId: normalizedRunId,
    wave: parsedWave,
    kills: parsedKills,
    bossesDefeated: parsedBosses,
    coresToGrant,
    nowMs,
  });
}

/**
 * Verifies Remove Ads Pass entitlement in Firestore, enforces runId idempotency,
 * and credits the matching 2x debrief bonus Atom Cores.
 */
async function claimRemoveAdsDoubleCores({
  uid,
  runId,
  baseDebriefCores = 0,
  store,
  nowMs = Date.now(),
}) {
  if (!uid) {
    return { verified: false, code: "UNAUTHENTICATED", reason: "Authentication required." };
  }
  if (!runId || typeof runId !== "string" || runId.trim().length === 0 || runId.length > 128) {
    return { verified: false, code: "INVALID_RUN_ID", reason: "A valid runId is required." };
  }
  const normalizedRunId = runId.trim();
  const parsedFallbackCores = Number(baseDebriefCores) || 0;
  if (!Number.isFinite(parsedFallbackCores) || parsedFallbackCores < 0) {
    return { verified: false, code: "INVALID_AMOUNT", reason: "Invalid debrief Atom Cores amount." };
  }
  const cappedFallbackCores = Math.min(Math.floor(parsedFallbackCores), MAX_DEBRIEF_CORES);

  return store.claimRemoveAdsDoubleCores({
    uid,
    runId: normalizedRunId,
    fallbackCores: cappedFallbackCores,
    maxDebriefCores: MAX_DEBRIEF_CORES,
    nowMs,
  });
}

/**
 * Atomically spends Atom Cores on the server to unlock a Silo Skin entitlement
 * or fulfill a tactical pack (Draft Rerolls / Alloy Reserve).
 */
async function spendAtomCores({ uid, itemId, skinId, store, nowMs = Date.now() }) {
  if (!uid) {
    return { verified: false, code: "UNAUTHENTICATED", reason: "Authentication required." };
  }
  const targetId = itemId || skinId;
  if (!targetId || typeof targetId !== "string") {
    return { verified: false, code: "INVALID_ITEM", reason: "Missing itemId or skinId." };
  }

  const skinCost = SKIN_CORE_PRICES[targetId];
  if (skinCost) {
    return store.spendCoresForSkin({ uid, skinId: targetId, cost: skinCost, nowMs });
  }

  const pack = TACTICAL_PACK_CATALOG[targetId];
  if (pack) {
    return store.spendCoresForPack({ uid, packId: targetId, pack, nowMs });
  }

  const item = ATOM_CORE_ITEM_CATALOG[targetId];
  if (item) {
    if (item.skinId) {
      return store.spendCoresForSkin({ uid, skinId: item.skinId, cost: item.cost, nowMs });
    }
    return store.spendCoresForItem({ uid, itemId: targetId, sku: item, nowMs });
  }

  return { verified: false, code: "INVALID_ITEM", reason: `Unknown itemId: ${targetId}` };
}

/**
 * Backward-compatible wrapper for unlocking a Silo Skin with Atom Cores.
 */
async function spendAtomCoresForSkin({ uid, skinId, store, nowMs = Date.now() }) {
  if (!uid) {
    return { verified: false, code: "UNAUTHENTICATED", reason: "Authentication required." };
  }
  const cost = getSkinCorePrice(skinId);
  if (typeof cost !== "number" || !Number.isFinite(cost) || cost <= 0) {
    const reason = typeof skinId === "string" ? `Unknown skinId: ${skinId}` : "Invalid skinId.";
    return { verified: false, code: "INVALID_SKIN", reason };
  }
  return store.spendCoresForSkin({ uid, skinId, cost, nowMs });
}

/**
 * Atomically spends Atom Cores on the server for skins or non-skin value items
 * (Alloy Supply Crates, Draft Reroll Packs).
 */
async function spendAtomCoresForItem({ uid, itemId, store, nowMs = Date.now() }) {
  if (!uid) {
    return { verified: false, code: "UNAUTHENTICATED", reason: "Authentication required." };
  }
  const sku = Object.hasOwn(ATOM_CORE_ITEM_CATALOG, itemId) ? ATOM_CORE_ITEM_CATALOG[itemId] : null;
  if (!sku) {
    return { verified: false, code: "INVALID_ITEM", reason: `Unknown Atom Core itemId: ${itemId}` };
  }
  if (sku.skinId) {
    return store.spendCoresForSkin({ uid, skinId: sku.skinId, cost: sku.cost, nowMs });
  }
  if (typeof store.spendCoresForItem === "function") {
    return store.spendCoresForItem({ uid, itemId, sku, nowMs });
  }
  return store.spendCoresForPack({ uid, packId: itemId, pack: sku, nowMs });
}

/**
 * Atomically consumes one Starter Kit bonus draft reroll from wallet.bonusDraftRerolls
 * with per-(runId, wave) or per-(runId, draftStep) idempotency so retries never double-charge.
 */
async function consumeBonusDraftReroll({ uid, runId, wave, draftStep, store, nowMs = Date.now() }) {
  if (!uid) {
    return { verified: false, code: "UNAUTHENTICATED", reason: "Authentication required." };
  }
  if (runId === undefined && wave === undefined && draftStep === undefined) {
    return store.consumeBonusDraftReroll({ uid, nowMs });
  }
  const normalizedRunId = typeof runId === "string" ? runId.trim() : "";
  if (!normalizedRunId || normalizedRunId.length > 128 || normalizedRunId.includes("/")) {
    return { verified: false, code: "INVALID_PARAMETERS", reason: "A valid runId is required." };
  }
  if (wave !== undefined) {
    if (!Number.isInteger(wave) || wave < 1) {
      return { verified: false, code: "INVALID_PARAMETERS", reason: "A valid positive wave number is required." };
    }
    const idempotencyKey = `${normalizedRunId}_w${wave}`;
    return store.consumeBonusDraftReroll({
      uid,
      idempotencyKey,
      runId: normalizedRunId,
      wave,
      nowMs,
    });
  }
  const parsedStep = Number(draftStep);
  if (!Number.isInteger(parsedStep) || parsedStep < 0) {
    return { verified: false, code: "INVALID_DRAFT_STEP", reason: "A non-negative integer draftStep is required." };
  }
  return store.consumeBonusDraftReroll({
    uid,
    runId: normalizedRunId,
    draftStep: parsedStep,
    nowMs,
  });
}

/**
 * Verifies entitlements.removeAdsOwned on the server, enforces per-runId idempotency,
 * caps bonus cores at 2,500, and atomically increments wallet.atomCores.
 */
async function claimRemoveAdsDebriefBonus({ uid, runId, baseDebriefCores, store, nowMs = Date.now() }) {
  if (!uid) {
    return { verified: false, code: "UNAUTHENTICATED", reason: "Authentication required." };
  }
  const normalizedRunId = typeof runId === "string" ? runId.trim() : "";
  if (!normalizedRunId || normalizedRunId.includes("/")) {
    return { verified: false, code: "INVALID_PARAMETERS", reason: "A valid runId is required." };
  }
  const parsedCores = Math.floor(Number(baseDebriefCores) || 0);
  const coresToGrant = Math.max(0, Math.min(parsedCores, MAX_DEBRIEF_BONUS_CORES));
  if (coresToGrant <= 0) {
    return { verified: false, code: "INVALID_CORES", reason: "Debrief bonus cores must be greater than zero." };
  }
  return store.claimRemoveAdsDebriefBonus({
    uid,
    runId: normalizedRunId,
    coresToGrant,
    nowMs,
  });
}

module.exports = {
  EXPECTED_PACKAGE_NAME,
  PRODUCT_CATALOG,
  SKIN_CORE_PRICES,
  ATOM_CORE_ITEM_CATALOG,
  AD_REWARD_CATALOG,
  isValidRunId,
  computeServerDebriefCores,
  MAX_DEBRIEF_CORES,
  MAX_DEBRIEF_BONUS_CORES,
  computeDebriefAtomCores,
  TACTICAL_PACK_CATALOG,
  getCatalogSku,
  getSkinCorePrice,
  hashPurchaseToken,
  extractRawQueryString,
  parseAdmobSsvQuery,
  isValidFirestoreDocId,
  normalizeSsvQuery,
  verifyPlayPurchase,
  handlePlayRtdnNotification,
  handleAdmobSsvCallback,
  spendAtomCores,
  spendAtomCoresForSkin,
  spendAtomCoresForItem,
  claimRunDebriefCores,
  claimRemoveAdsDoubleCores,
  consumeBonusDraftReroll,
  claimRemoveAdsDebriefBonus,
};
