"use strict";

const { onCall, onRequest, HttpsError } = require("firebase-functions/v2/https");
const { onMessagePublished } = require("firebase-functions/v2/pubsub");
const { defineSecret } = require("firebase-functions/params");
const admin = require("firebase-admin");
const { google } = require("googleapis");
const {
  AD_REWARD_CATALOG,
  computeServerDebriefCores,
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

    async recordVerifiedAdReward({ uid, txId, placement, runId, placementConfig, utcDateKey, nowMs }) {
      const config = placementConfig || AD_REWARD_CATALOG[placement];
      const dateKey = utcDateKey || new Date(nowMs).toISOString().slice(0, 10);
      return db.runTransaction(async (tx) => {
        const userRef = db.collection("users").document(uid);
        const rewardRef = userRef.collection("ad_rewards").doc(txId);
        const walletRef = userRef.collection("monetization").doc("wallet");
        const dailyCapRef = userRef.collection("ad_daily_caps").doc(`${dateKey}_${placement}`);
        const runClaimRef = config.requiresRunId ? userRef.collection("ad_run_claims").doc(runId) : null;
        const runRef = config.requiresRunId ? userRef.collection("runs").doc(runId) : null;

        const reads = [tx.get(rewardRef), tx.get(walletRef), tx.get(dailyCapRef)];
        if (config.requiresRunId) {
          reads.push(tx.get(runClaimRef), tx.get(runRef));
        }
        const [rewardSnap, walletSnap, dailyCapSnap, runClaimSnap, runSnap] = await Promise.all(reads);

        if (rewardSnap.exists) {
          return { status: "DUPLICATE_TRANSACTION", coresAwarded: 0 };
        }

        if (config.requiresRunId) {
          if (runClaimSnap && runClaimSnap.exists) {
            return {
              status: "DUPLICATE_RUN_CLAIM",
              coresAwarded: 0,
              reason: "Reward has already been claimed for this run.",
            };
          }
          if (!runSnap || !runSnap.exists) {
            return {
              status: "RUN_NOT_FOUND",
              coresAwarded: 0,
              reason: "No verified server run record exists for this runId.",
            };
          }
        }

        const coresToGrant = config.requiresRunId
          ? computeServerDebriefCores(runSnap.data(), config)
          : 0;

        const dailyCap = dailyCapSnap.exists ? dailyCapSnap.data() : { claims: 0, coresAwarded: 0 };
        const claimsToday = Number(dailyCap.claims) || 0;
        const coresToday = Number(dailyCap.coresAwarded) || 0;
        if (claimsToday >= config.maxDailyClaims || coresToday + coresToGrant > config.maxDailyCores) {
          return {
            status: "DAILY_CAP_EXCEEDED",
            coresAwarded: 0,
            reason: "Daily rewarded ad cap exceeded.",
          };
        }

        const wallet = walletSnap.exists ? walletSnap.data() : { atomCores: 0, bonusDraftRerolls: 0 };
        const nextWallet = {
          atomCores: (wallet.atomCores || 0) + coresToGrant,
          bonusDraftRerolls: wallet.bonusDraftRerolls || 0,
          updatedAtMs: nowMs,
        };

        tx.set(rewardRef, { txId, placement, runId, coresAwarded: coresToGrant, verifiedAtMs: nowMs });
        if (config.requiresRunId && runClaimRef) {
          tx.set(runClaimRef, { runId, txId, placement, coresAwarded: coresToGrant, claimedAtMs: nowMs });
        }
        tx.set(
          dailyCapRef,
          {
            dateKey,
            placement,
            claims: claimsToday + 1,
            coresAwarded: coresToday + coresToGrant,
            updatedAtMs: nowMs,
          },
          { merge: true }
        );
        tx.set(walletRef, nextWallet, { merge: true });
        return { status: "REWARD_GRANTED", coresAwarded: coresToGrant, wallet: nextWallet };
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

exports.admobSsvCallback = onRequest(async (req, res) => {
  try {
    const keyId = String(req.query.key_id || "");
    const keysRes = await fetch("https://www.gstatic.com/admob/reward/verifier-keys.json");
    const keysJson = await keysRes.json();
    const keyEntry = (keysJson.keys || []).find((k) => String(k.keyId) === keyId);
    const rawQueryString = req.originalUrl.includes("?") ? req.originalUrl.split("?")[1] : "";

    const result = await handleAdmobSsvCallback({
      rawQueryString,
      query: req.query,
      publicKeyPem: keyEntry ? keyEntry.pem : null,
      store: createFirestoreStore(),
    });
    res.status(result.verified ? 200 : 400).json(result);
  } catch (err) {
    res.status(500).json({ verified: false, reason: err.message });
  }
});
