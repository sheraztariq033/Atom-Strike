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
  consumeBonusDraftReroll,
  claimRemoveAdsDebriefBonus,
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

    async getWalletAndEntitlements(uid) {
      const walletRef = db.collection("users").doc(uid).collection("monetization").doc("wallet");
      const entRef = db.collection("users").doc(uid).collection("monetization").doc("entitlements");
      const [walletSnap, entSnap] = await Promise.all([walletRef.get(), entRef.get()]);
      const wallet = walletSnap.exists ? walletSnap.data() : { atomCores: 0, bonusDraftRerolls: 0 };
      const entitlements = entSnap.exists ? entSnap.data() : { removeAdsOwned: false, ownedSkins: [] };
      return { wallet, entitlements };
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

    async consumeBonusDraftReroll({ uid, nowMs }) {
      return db.runTransaction(async (tx) => {
        const walletRef = db.collection("users").doc(uid).collection("monetization").doc("wallet");
        const walletSnap = await tx.get(walletRef);
        const wallet = walletSnap.exists ? walletSnap.data() : { atomCores: 0, bonusDraftRerolls: 0 };
        const currentRerolls = Number(wallet.bonusDraftRerolls) || 0;
        if (currentRerolls <= 0) {
          return { verified: false, code: "NO_BONUS_REROLLS", reason: "No Starter Kit draft rerolls remaining." };
        }
        const nextWallet = {
          ...wallet,
          atomCores: Number(wallet.atomCores) || 0,
          bonusDraftRerolls: currentRerolls - 1,
          updatedAtMs: nowMs,
        };
        tx.set(walletRef, nextWallet, { merge: true });
        return { verified: true, code: "REROLL_CONSUMED", wallet: nextWallet };
      });
    },

    async claimRemoveAdsDebriefBonus({ uid, runId, coresToGrant, nowMs }) {
      return db.runTransaction(async (tx) => {
        const walletRef = db.collection("users").doc(uid).collection("monetization").doc("wallet");
        const entRef = db.collection("users").doc(uid).collection("monetization").doc("entitlements");
        const txId = `remove_ads_debrief_${runId}`;
        const rewardRef = db.collection("users").doc(uid).collection("ad_rewards").doc(txId);
        const [walletSnap, entSnap, rewardSnap] = await Promise.all([
          tx.get(walletRef),
          tx.get(entRef),
          tx.get(rewardRef),
        ]);
        const ent = entSnap.exists ? entSnap.data() : { removeAdsOwned: false, ownedSkins: [] };
        if (!ent.removeAdsOwned) {
          return {
            verified: false,
            code: "REMOVE_ADS_REQUIRED",
            reason: "Remove Ads Pass entitlement is required for instant 2x debrief claims.",
          };
        }
        if (rewardSnap.exists) {
          return {
            verified: false,
            code: "ALREADY_CLAIMED",
            reason: "2x debrief Atom Cores already claimed for this run.",
          };
        }
        const wallet = walletSnap.exists ? walletSnap.data() : { atomCores: 0, bonusDraftRerolls: 0 };
        const nextWallet = {
          atomCores: (Number(wallet.atomCores) || 0) + coresToGrant,
          bonusDraftRerolls: Number(wallet.bonusDraftRerolls) || 0,
          updatedAtMs: nowMs,
        };
        tx.set(rewardRef, {
          txId,
          placement: "double_debrief_cores",
          runId,
          coresAwarded: coresToGrant,
          source: "remove_ads_pass",
          verifiedAtMs: nowMs,
        });
        tx.set(walletRef, nextWallet, { merge: true });
        return {
          verified: true,
          code: "REWARD_GRANTED",
          coresAwarded: coresToGrant,
          wallet: nextWallet,
        };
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
    const { productId, purchaseToken, packageName, orderId, isRestore } = request.data || {};
    const store = createFirestoreStore();
    const playApi = createPlayDeveloperApi(PLAY_PUBLISHER_SA_JSON.value());
    return verifyPlayPurchase({
      uid: request.auth.uid,
      packageName,
      productId,
      purchaseToken,
      orderId,
      isRestore: Boolean(isRestore),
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

exports.consumeBonusDraftReroll = onCall({ enforceAppCheck: true }, async (request) => {
  if (!request.auth) {
    throw new HttpsError("unauthenticated", "Firebase Auth ID token is required.");
  }
  return consumeBonusDraftReroll({
    uid: request.auth.uid,
    store: createFirestoreStore(),
  });
});

exports.claimRemoveAdsDebriefBonus = onCall({ enforceAppCheck: true }, async (request) => {
  if (!request.auth) {
    throw new HttpsError("unauthenticated", "Firebase Auth ID token is required.");
  }
  const { runId, baseDebriefCores } = request.data || {};
  return claimRemoveAdsDebriefBonus({
    uid: request.auth.uid,
    runId,
    baseDebriefCores,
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
