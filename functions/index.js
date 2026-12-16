"use strict";

const { onCall, onRequest, HttpsError } = require("firebase-functions/v2/https");
const { onMessagePublished } = require("firebase-functions/v2/pubsub");
const { defineSecret } = require("firebase-functions/params");
const admin = require("firebase-admin");
const { google } = require("googleapis");
const {
  verifyPlayPurchase,
  handlePlayRtdnNotification,
  handleAdmobSsvCallback,
  spendAtomCoresForSkin,
} = require("./src/monetizationService");

admin.initializeApp();
const db = admin.firestore();

// Google Play Developer API service account JSON lives strictly in Secret Manager (never in Android client).
const PLAY_PUBLISHER_SA_JSON = defineSecret("GOOGLE_PLAY_PUBLISHER_SERVICE_ACCOUNT");

function createFirestoreStore() {
  return {
    async getPurchaseReceipt(tokenHash) {
      const snap = await db.collection("play_receipts").doc(tokenHash).get();
      return snap.exists ? snap.data() : null;
    },

    async applyVerifiedPurchase({ uid, tokenHash, productId, orderId, sku, nowMs }) {
      return db.runTransaction(async (tx) => {
        const receiptRef = db.collection("play_receipts").doc(tokenHash);
        const walletRef = db.collection("users").document(uid).collection("monetization").doc("wallet");
        const entRef = db.collection("users").document(uid).collection("monetization").doc("entitlements");
        const userReceiptRef = db.collection("users").document(uid).collection("purchases").doc(tokenHash);

        const [walletSnap, entSnap] = await Promise.all([tx.get(walletRef), tx.get(entRef)]);
        const wallet = walletSnap.exists ? walletSnap.data() : { atomCores: 0, bonusDraftRerolls: 0 };
        const ent = entSnap.exists ? entSnap.data() : { removeAdsOwned: false, ownedSkins: [] };

        const nextWallet = {
          atomCores: (wallet.atomCores || 0) + sku.atomCores,
          bonusDraftRerolls: (wallet.bonusDraftRerolls || 0) + sku.bonusDraftRerolls,
          updatedAtMs: nowMs,
        };
        const ownedSkins = new Set(Array.isArray(ent.ownedSkins) ? ent.ownedSkins : []);
        if (sku.skinId) ownedSkins.add(sku.skinId);

        const nextEntitlements = {
          removeAdsOwned: Boolean(ent.removeAdsOwned) || Boolean(sku.removeAds),
          ownedSkins: Array.from(ownedSkins).sort(),
          updatedAtMs: nowMs,
        };

        const receiptDoc = {
          uid,
          productId,
          orderId,
          status: "VERIFIED",
          verifiedAtMs: nowMs,
        };

        tx.set(receiptRef, receiptDoc);
        tx.set(userReceiptRef, receiptDoc);
        tx.set(walletRef, nextWallet, { merge: true });
        tx.set(entRef, nextEntitlements, { merge: true });

        return { wallet: nextWallet, entitlements: nextEntitlements };
      });
    },

    async revokeRefundedPurchase({ uid, tokenHash, sku, nowMs }) {
      return db.runTransaction(async (tx) => {
        const receiptRef = db.collection("play_receipts").doc(tokenHash);
        const walletRef = db.collection("users").document(uid).collection("monetization").doc("wallet");
        const entRef = db.collection("users").document(uid).collection("monetization").doc("entitlements");
        const userReceiptRef = db.collection("users").document(uid).collection("purchases").doc(tokenHash);

        const [walletSnap, entSnap] = await Promise.all([tx.get(walletRef), tx.get(entRef)]);
        const wallet = walletSnap.exists ? walletSnap.data() : { atomCores: 0, bonusDraftRerolls: 0 };
        const ent = entSnap.exists ? entSnap.data() : { removeAdsOwned: false, ownedSkins: [] };

        const nextWallet = {
          atomCores: Math.max(0, (wallet.atomCores || 0) - (sku ? sku.atomCores : 0)),
          bonusDraftRerolls: Math.max(0, (wallet.bonusDraftRerolls || 0) - (sku ? sku.bonusDraftRerolls : 0)),
          updatedAtMs: nowMs,
        };
        const ownedSkins = new Set(Array.isArray(ent.ownedSkins) ? ent.ownedSkins : []);
        if (sku && sku.skinId) ownedSkins.delete(sku.skinId);

        const nextEntitlements = {
          removeAdsOwned: sku && sku.removeAds ? false : Boolean(ent.removeAdsOwned),
          ownedSkins: Array.from(ownedSkins).sort(),
          updatedAtMs: nowMs,
        };

        tx.set(receiptRef, { status: "REFUNDED", refundedAtMs: nowMs }, { merge: true });
        tx.set(userReceiptRef, { status: "REFUNDED", refundedAtMs: nowMs }, { merge: true });
        tx.set(walletRef, nextWallet, { merge: true });
        tx.set(entRef, nextEntitlements, { merge: true });

        return { wallet: nextWallet, entitlements: nextEntitlements };
      });
    },

    async hasAdRewardTransaction(uid, txId) {
      const snap = await db.collection("users").document(uid).collection("ad_rewards").doc(txId).get();
      return snap.exists;
    },

    async recordVerifiedAdReward({ uid, txId, placement, runId, coresToGrant, nowMs }) {
      return db.runTransaction(async (tx) => {
        const rewardRef = db.collection("users").document(uid).collection("ad_rewards").doc(txId);
        const walletRef = db.collection("users").document(uid).collection("monetization").doc("wallet");
        const walletSnap = await tx.get(walletRef);
        const wallet = walletSnap.exists ? walletSnap.data() : { atomCores: 0, bonusDraftRerolls: 0 };
        const nextWallet = {
          atomCores: (wallet.atomCores || 0) + coresToGrant,
          bonusDraftRerolls: wallet.bonusDraftRerolls || 0,
          updatedAtMs: nowMs,
        };
        tx.set(rewardRef, { txId, placement, runId, coresAwarded: coresToGrant, verifiedAtMs: nowMs });
        tx.set(walletRef, nextWallet, { merge: true });
        return { wallet: nextWallet };
      });
    },

    async spendCoresForSkin({ uid, skinId, cost, nowMs }) {
      return db.runTransaction(async (tx) => {
        const walletRef = db.collection("users").document(uid).collection("monetization").doc("wallet");
        const entRef = db.collection("users").document(uid).collection("monetization").doc("entitlements");
        const [walletSnap, entSnap] = await Promise.all([tx.get(walletRef), tx.get(entRef)]);
        const wallet = walletSnap.exists ? walletSnap.data() : { atomCores: 0, bonusDraftRerolls: 0 };
        const ent = entSnap.exists ? entSnap.data() : { removeAdsOwned: false, ownedSkins: [] };
        const owned = new Set(Array.isArray(ent.ownedSkins) ? ent.ownedSkins : []);
        if (owned.has(skinId)) {
          return { verified: false, code: "ALREADY_OWNED", reason: "Skin is already owned." };
        }
        if ((wallet.atomCores || 0) < cost) {
          return { verified: false, code: "INSUFFICIENT_CORES", reason: "Insufficient Atom Cores." };
        }
        owned.add(skinId);
        const nextWallet = { ...wallet, atomCores: wallet.atomCores - cost, updatedAtMs: nowMs };
        const nextEnt = { ...ent, ownedSkins: Array.from(owned).sort(), updatedAtMs: nowMs };
        tx.set(walletRef, nextWallet, { merge: true });
        tx.set(entRef, nextEnt, { merge: true });
        return { verified: true, code: "UNLOCKED", wallet: nextWallet, entitlements: nextEnt };
      });
    },
  };
}

function createPlayDeveloperApi(serviceAccountJson) {
  const credentials = JSON.parse(serviceAccountJson);
  const auth = new google.auth.GoogleAuth({
    credentials,
    scopes: ["https://www.googleapis.com/auth/androidpublisher"],
  });
  const publisher = google.androidpublisher({ version: "v3", auth });

  return {
    async getProductPurchase({ packageName, productId, purchaseToken }) {
      const res = await publisher.purchases.products.get({
        packageName,
        productId,
        token: purchaseToken,
      });
      return res.data;
    },
    async acknowledgeProductPurchase({ packageName, productId, purchaseToken }) {
      await publisher.purchases.products.acknowledge({
        packageName,
        productId,
        token: purchaseToken,
      });
    },
  };
}

exports.verifyPlayPurchase = onCall(
  { enforceAppCheck: true, secrets: [PLAY_PUBLISHER_SA_JSON] },
  async (request) => {
    if (!request.auth) {
      throw new HttpsError("unauthenticated", "Firebase Auth ID token is required.");
    }
    const { productId, purchaseToken, packageName, orderId } = request.data || {};
    const store = createFirestoreStore();
    const playApi = createPlayDeveloperApi(PLAY_PUBLISHER_SA_JSON.value());
    return verifyPlayPurchase({
      uid: request.auth.uid,
      packageName,
      productId,
      purchaseToken,
      orderId,
      store,
      playApi,
    });
  }
);

exports.spendAtomCores = onCall({ enforceAppCheck: true }, async (request) => {
  if (!request.auth) {
    throw new HttpsError("unauthenticated", "Firebase Auth ID token is required.");
  }
  const { skinId } = request.data || {};
  return spendAtomCoresForSkin({
    uid: request.auth.uid,
    skinId,
    store: createFirestoreStore(),
  });
});

exports.handlePlayRtdn = onMessagePublished("play-rtdn-notifications", async (event) => {
  const messageDataBase64 = event.data && event.data.message && event.data.message.data;
  return handlePlayRtdnNotification({
    messageDataBase64,
    store: createFirestoreStore(),
  });
});

const ADMOB_VERIFIER_KEYS_URL = "https://www.gstatic.com/admob/reward/verifier-keys.json";
const ADMOB_KEYS_CACHE_TTL_MS = 24 * 60 * 60 * 1000;
const ADMOB_KEYS_REFRESH_COOLDOWN_MS = 60 * 1000;
const ADMOB_KEYS_FETCH_TIMEOUT_MS = 5000;

let admobKeysCache = {
  keysById: null,
  fetchedAtMs: 0,
  lastMissRefreshAtMs: null,
};
let inFlightKeysFetch = null;

function isNonEmptyString(value) {
  return typeof value === "string" && value.trim().length > 0;
}

async function fetchAdmobVerifierKeys() {
  const keysRes = await fetch(ADMOB_VERIFIER_KEYS_URL, {
    signal: AbortSignal.timeout(ADMOB_KEYS_FETCH_TIMEOUT_MS),
  });
  if (!keysRes || !keysRes.ok) {
    const status = keysRes && typeof keysRes.status === "number" ? keysRes.status : "unknown";
    throw new Error(`Failed to fetch AdMob verifier keys (HTTP ${status}).`);
  }

  const keysJson = await keysRes.json();
  if (!keysJson || !Array.isArray(keysJson.keys)) {
    throw new Error("Malformed AdMob verifier keys payload.");
  }

  const keysById = new Map();
  for (const entry of keysJson.keys) {
    if (entry && entry.keyId != null && isNonEmptyString(entry.pem)) {
      keysById.set(String(entry.keyId), entry.pem);
    }
  }
  if (keysById.size === 0) {
    throw new Error("AdMob verifier keys payload contained no valid keys.");
  }

  return keysById;
}

async function refreshAdmobVerifierKeys() {
  if (!inFlightKeysFetch) {
    inFlightKeysFetch = fetchAdmobVerifierKeys()
      .then((keysById) => {
        admobKeysCache = {
          keysById,
          fetchedAtMs: Date.now(),
          lastMissRefreshAtMs: admobKeysCache.lastMissRefreshAtMs,
        };
        return keysById;
      })
      .finally(() => {
        inFlightKeysFetch = null;
      });
  }
  return inFlightKeysFetch;
}

async function getAdmobVerifierKey(keyId) {
  const nowMs = Date.now();
  const hasFreshCache =
    admobKeysCache.keysById !== null &&
    nowMs - admobKeysCache.fetchedAtMs < ADMOB_KEYS_CACHE_TTL_MS;

  if (hasFreshCache) {
    const cachedPem = admobKeysCache.keysById.get(keyId);
    if (cachedPem) {
      return cachedPem;
    }
    const inCooldown =
      admobKeysCache.lastMissRefreshAtMs !== null &&
      nowMs - admobKeysCache.lastMissRefreshAtMs < ADMOB_KEYS_REFRESH_COOLDOWN_MS;
    if (inCooldown) {
      return null;
    }
    admobKeysCache.lastMissRefreshAtMs = nowMs;
    const refreshedKeys = await refreshAdmobVerifierKeys();
    return refreshedKeys.get(keyId) || null;
  }

  const keysById = await refreshAdmobVerifierKeys();
  return keysById.get(keyId) || null;
}

exports.admobSsvCallback = onRequest(async (req, res) => {
  try {
    if (req.method !== "GET") {
      if (typeof res.set === "function") {
        res.set("Allow", "GET");
      }
      res.status(405).json({
        verified: false,
        code: "METHOD_NOT_ALLOWED",
        reason: "Only GET requests are allowed.",
      });
      return;
    }

    const query = req.query && typeof req.query === "object" ? req.query : {};
    if (
      !isNonEmptyString(query.signature) ||
      !isNonEmptyString(query.key_id) ||
      !isNonEmptyString(query.transaction_id) ||
      !isNonEmptyString(query.user_id)
    ) {
      res.status(400).json({
        verified: false,
        code: "MISSING_PARAMETERS",
        reason: "Missing required AdMob SSV parameters.",
      });
      return;
    }

    const publicKeyPem = await getAdmobVerifierKey(query.key_id);
    const requestUrl =
      typeof req.originalUrl === "string"
        ? req.originalUrl
        : typeof req.url === "string"
          ? req.url
          : "";
    const queryStart = requestUrl.indexOf("?");
    const rawQueryString = queryStart >= 0 ? requestUrl.slice(queryStart + 1) : "";

    const result = await handleAdmobSsvCallback({
      rawQueryString,
      query,
      publicKeyPem,
      store: createFirestoreStore(),
    });
    res.status(result.verified ? 200 : 400).json(result);
  } catch (err) {
    console.error("admobSsvCallback failed:", err);
    res.status(500).json({
      verified: false,
      code: "INTERNAL_ERROR",
      reason: "Internal server error.",
    });
  }
});
