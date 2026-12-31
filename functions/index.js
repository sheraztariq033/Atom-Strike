"use strict";

const { onCall, onRequest, HttpsError } = require("firebase-functions/v2/https");
const { onMessagePublished } = require("firebase-functions/v2/pubsub");
const { defineSecret } = require("firebase-functions/params");
const admin = require("firebase-admin");
const { google } = require("googleapis");
const {
  EXPECTED_PACKAGE_NAME,
  AD_REWARD_CATALOG,
  computeServerDebriefCores,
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
} = require("./src/monetizationService");

function assertValidFirestoreDocId(value, fieldName) {
  if (!isValidFirestoreDocId(value)) {
    throw new Error(`Invalid Firestore document ID for ${fieldName}.`);
  }
}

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
        const walletRef = db.collection("users").doc(uid).collection("monetization").doc("wallet");
        const entRef = db.collection("users").doc(uid).collection("monetization").doc("entitlements");
        const userReceiptRef = db.collection("users").doc(uid).collection("purchases").doc(tokenHash);

        const [receiptSnap, walletSnap, entSnap] = await Promise.all([
          tx.get(receiptRef),
          tx.get(walletRef),
          tx.get(entRef),
        ]);
        if (receiptSnap.exists) {
          const existingReceipt = receiptSnap.data() || {};
          if (existingReceipt.status === "REFUNDED" || existingReceipt.status === "VOIDED") {
            return {
              applied: false,
              code: "REFUNDED_TOKEN",
              reason: "This purchase has been refunded or voided and cannot be re-claimed.",
            };
          }
          return {
            applied: false,
            code: "DUPLICATE_TOKEN",
            reason: "Purchase token has already been verified and fulfilled.",
          };
        }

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

        return { applied: true, code: "VERIFIED", wallet: nextWallet, entitlements: nextEntitlements };
      });
    },

    async revokeRefundedPurchase({ uid, tokenHash, sku, nowMs }) {
      return db.runTransaction(async (tx) => {
        const receiptRef = db.collection("play_receipts").doc(tokenHash);
        const walletRef = db.collection("users").doc(uid).collection("monetization").doc("wallet");
        const entRef = db.collection("users").doc(uid).collection("monetization").doc("entitlements");
        const userReceiptRef = db.collection("users").doc(uid).collection("purchases").doc(tokenHash);

        const [receiptSnap, walletSnap, entSnap] = await Promise.all([
          tx.get(receiptRef),
          tx.get(walletRef),
          tx.get(entRef),
        ]);
        if (!receiptSnap.exists) {
          return { revoked: false, action: "UNKNOWN_RECEIPT" };
        }
        const existingReceipt = receiptSnap.data() || {};
        if (existingReceipt.status === "REFUNDED") {
          return { revoked: false, action: "ALREADY_REFUNDED" };
        }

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

        return { revoked: true, action: "REVOKED", wallet: nextWallet, entitlements: nextEntitlements };
      });
    },

    async hasAdRewardTransaction(uid, txId) {
      assertValidFirestoreDocId(uid, "uid");
      assertValidFirestoreDocId(txId, "txId");
      const snap = await db.collection("users").doc(uid).collection("ad_rewards").doc(txId).get();
      return snap.exists;
    },

    async recordVerifiedAdReward({ uid, txId, placement, runId, placementConfig, utcDateKey, nowMs }) {
      assertValidFirestoreDocId(uid, "uid");
      assertValidFirestoreDocId(txId, "txId");
      const config = placementConfig || AD_REWARD_CATALOG[placement];
      const dateKey = utcDateKey || new Date(nowMs).toISOString().slice(0, 10);
      if (config && config.requiresRunId) {
        assertValidFirestoreDocId(runId, "runId");
      }
      return db.runTransaction(async (tx) => {
        const userRef = db.collection("users").doc(uid);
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
          return {
            recorded: false,
            status: "DUPLICATE_TRANSACTION",
            code: "DUPLICATE_TRANSACTION",
            coresAwarded: 0,
            message: "SSV transaction already processed.",
          };
        }

        if (config.requiresRunId) {
          if (runClaimSnap && runClaimSnap.exists) {
            return {
              recorded: false,
              status: "DUPLICATE_RUN_CLAIM",
              code: "DUPLICATE_RUN_CLAIM",
              coresAwarded: 0,
              reason: "Reward has already been claimed for this run.",
            };
          }
          if (!runSnap || !runSnap.exists) {
            return {
              recorded: false,
              status: "RUN_NOT_FOUND",
              code: "RUN_NOT_FOUND",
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
            recorded: false,
            status: "DAILY_CAP_EXCEEDED",
            code: "DAILY_CAP_EXCEEDED",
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
        return {
          recorded: true,
          status: "REWARD_GRANTED",
          code: "REWARD_GRANTED",
          coresAwarded: coresToGrant,
          wallet: nextWallet,
        };
      });
    },

    async spendCoresForSkin({ uid, skinId, cost, nowMs }) {
      if (typeof skinId !== "string" || !skinId) {
        return { verified: false, code: "INVALID_SKIN", reason: "Invalid skinId." };
      }
      if (typeof cost !== "number" || !Number.isFinite(cost) || cost <= 0) {
        return { verified: false, code: "INVALID_COST", reason: "Invalid skin cost." };
      }
      return db.runTransaction(async (tx) => {
        const walletRef = db.collection("users").doc(uid).collection("monetization").doc("wallet");
        const entRef = db.collection("users").doc(uid).collection("monetization").doc("entitlements");
        const [walletSnap, entSnap] = await Promise.all([tx.get(walletRef), tx.get(entRef)]);
        const wallet = walletSnap.exists ? walletSnap.data() : { atomCores: 0, bonusDraftRerolls: 0 };
        const ent = entSnap.exists ? entSnap.data() : { removeAdsOwned: false, ownedSkins: [] };
        const owned = new Set(Array.isArray(ent.ownedSkins) ? ent.ownedSkins : []);
        if (owned.has(skinId)) {
          return { verified: false, code: "ALREADY_OWNED", reason: "Skin is already owned." };
        }
        const currentCores = Number.isFinite(wallet.atomCores) ? wallet.atomCores : 0;
        if (currentCores < cost) {
          return { verified: false, code: "INSUFFICIENT_CORES", reason: "Insufficient Atom Cores." };
        }
        owned.add(skinId);
        const nextWallet = { ...wallet, atomCores: currentCores - cost, updatedAtMs: nowMs };
        const nextEnt = { ...ent, ownedSkins: Array.from(owned).sort(), updatedAtMs: nowMs };
        tx.set(walletRef, nextWallet, { merge: true });
        tx.set(entRef, nextEnt, { merge: true });
        return { verified: true, code: "UNLOCKED", wallet: nextWallet, entitlements: nextEnt };
      });
    },

    async claimRunDebriefCores({ uid, runId, wave, kills, bossesDefeated, coresToGrant, nowMs }) {
      return db.runTransaction(async (tx) => {
        const userRef = db.collection("users").doc(uid);
        const runRewardRef = userRef.collection("run_rewards").doc(runId);
        const walletRef = userRef.collection("monetization").doc("wallet");
        const entRef = userRef.collection("monetization").doc("entitlements");

        const [runRewardSnap, walletSnap, entSnap] = await Promise.all([
          tx.get(runRewardRef),
          tx.get(walletRef),
          tx.get(entRef),
        ]);
        const wallet = walletSnap.exists ? walletSnap.data() : { atomCores: 0, bonusDraftRerolls: 0 };
        const ent = entSnap.exists ? entSnap.data() : { removeAdsOwned: false, ownedSkins: [] };

        if (runRewardSnap.exists && runRewardSnap.data().baseClaimedAtMs) {
          return {
            verified: false,
            code: "DUPLICATE_RUN_REWARD",
            reason: "Debrief Atom Cores have already been credited for this run.",
            wallet,
            entitlements: ent,
          };
        }

        const nextWallet = {
          atomCores: (wallet.atomCores || 0) + coresToGrant,
          bonusDraftRerolls: wallet.bonusDraftRerolls || 0,
          updatedAtMs: nowMs,
        };
        tx.set(
          runRewardRef,
          {
            runId,
            wave,
            kills,
            bossesDefeated,
            baseCoresAwarded: coresToGrant,
            baseClaimedAtMs: nowMs,
          },
          { merge: true }
        );
        tx.set(walletRef, nextWallet, { merge: true });
        return {
          verified: true,
          code: "DEBRIEF_CORES_CREDITED",
          message: `Credited +${coresToGrant} debrief Atom Cores.`,
          coresAwarded: coresToGrant,
          wallet: nextWallet,
          entitlements: ent,
        };
      });
    },

    async claimRemoveAdsDoubleCores({ uid, runId, fallbackCores, maxDebriefCores, nowMs }) {
      return db.runTransaction(async (tx) => {
        const userRef = db.collection("users").doc(uid);
        const runRewardRef = userRef.collection("run_rewards").doc(runId);
        const walletRef = userRef.collection("monetization").doc("wallet");
        const entRef = userRef.collection("monetization").doc("entitlements");

        const [runRewardSnap, walletSnap, entSnap] = await Promise.all([
          tx.get(runRewardRef),
          tx.get(walletRef),
          tx.get(entRef),
        ]);
        const wallet = walletSnap.exists ? walletSnap.data() : { atomCores: 0, bonusDraftRerolls: 0 };
        const ent = entSnap.exists ? entSnap.data() : { removeAdsOwned: false, ownedSkins: [] };

        if (!ent.removeAdsOwned) {
          return {
            verified: false,
            code: "REMOVE_ADS_NOT_OWNED",
            reason: "Remove Ads Pass is required for instant 2x debrief Atom Cores.",
          };
        }

        const existingReward = runRewardSnap.exists ? runRewardSnap.data() : null;
        if (existingReward && existingReward.doubleClaimed) {
          return {
            verified: false,
            code: "DUPLICATE_DOUBLE_CLAIM",
            reason: "2x debrief Atom Cores have already been claimed for this run.",
            wallet,
            entitlements: ent,
          };
        }

        const authoritativeBase =
          existingReward && existingReward.baseCoresAwarded > 0
            ? existingReward.baseCoresAwarded
            : fallbackCores;
        const coresToGrant = Math.max(0, Math.min(Number(authoritativeBase) || 0, maxDebriefCores));
        if (coresToGrant <= 0) {
          return {
            verified: false,
            code: "INVALID_AMOUNT",
            reason: "No debrief Atom Cores available to double for this run.",
          };
        }

        const nextWallet = {
          atomCores: (wallet.atomCores || 0) + coresToGrant,
          bonusDraftRerolls: wallet.bonusDraftRerolls || 0,
          updatedAtMs: nowMs,
        };
        tx.set(
          runRewardRef,
          {
            runId,
            doubleClaimed: true,
            doubleCoresAwarded: coresToGrant,
            doubleClaimedAtMs: nowMs,
          },
          { merge: true }
        );
        tx.set(walletRef, nextWallet, { merge: true });
        return {
          verified: true,
          code: "DOUBLE_CORES_CREDITED",
          message: `Remove Ads Pass active — +${coresToGrant} bonus Atom Cores credited.`,
          coresAwarded: coresToGrant,
          wallet: nextWallet,
          entitlements: ent,
        };
      });
    },

    async consumeBonusDraftReroll({ uid, idempotencyKey, runId, wave, draftStep, nowMs }) {
      return db.runTransaction(async (tx) => {
        const userRef = db.collection("users").doc(uid);
        const rerollKey =
          idempotencyKey || `${runId.replace(/[^a-zA-Z0-9_-]/g, "_")}_step_${draftStep}`;
        const rerollRef = userRef.collection("draft_rerolls").doc(rerollKey);
        const walletRef = userRef.collection("monetization").doc("wallet");
        const entRef = userRef.collection("monetization").doc("entitlements");

        const [rerollSnap, walletSnap, entSnap] = await Promise.all([
          tx.get(rerollRef),
          tx.get(walletRef),
          tx.get(entRef),
        ]);
        const wallet = walletSnap.exists ? walletSnap.data() : { atomCores: 0, bonusDraftRerolls: 0 };
        const ent = entSnap.exists ? entSnap.data() : { removeAdsOwned: false, ownedSkins: [] };

        if (rerollSnap.exists) {
          return {
            verified: true,
            code: wave !== undefined ? "DUPLICATE_REROLL" : "ALREADY_CONSUMED",
            duplicate: true,
            message: "Starter Kit reroll already redeemed.",
            wallet,
            entitlements: ent,
          };
        }

        const currentRerolls = wallet.bonusDraftRerolls || 0;
        if (currentRerolls < 1) {
          return {
            verified: false,
            code: wave !== undefined ? "NO_BONUS_REROLLS" : "INSUFFICIENT_REROLLS",
            reason: "No Starter Kit draft rerolls remaining.",
            wallet,
            entitlements: ent,
          };
        }

        const nextWallet = {
          ...wallet,
          bonusDraftRerolls: currentRerolls - 1,
          updatedAtMs: nowMs,
        };
        tx.set(rerollRef, { runId, wave: wave ?? null, draftStep: draftStep ?? null, consumedAtMs: nowMs });
        tx.set(walletRef, nextWallet, { merge: true });
        return {
          verified: true,
          code: "REROLL_CONSUMED",
          duplicate: false,
          message: "Starter Kit draft reroll verified and applied.",
          wallet: nextWallet,
          entitlements: ent,
        };
      });
    },

    async claimRemoveAdsDebriefBonus({ uid, runId, coresToGrant, nowMs }) {
      return db.runTransaction(async (tx) => {
        const walletRef = db.collection("users").doc(uid).collection("monetization").doc("wallet");
        const entRef = db.collection("users").doc(uid).collection("monetization").doc("entitlements");
        const claimRef = db.collection("users").doc(uid).collection("debrief_bonuses").doc(runId);
        const [walletSnap, entSnap, claimSnap] = await Promise.all([
          tx.get(walletRef),
          tx.get(entRef),
          tx.get(claimRef),
        ]);
        const wallet = walletSnap.exists ? walletSnap.data() : { atomCores: 0, bonusDraftRerolls: 0 };
        const ent = entSnap.exists ? entSnap.data() : { removeAdsOwned: false, ownedSkins: [] };

        if (!ent.removeAdsOwned) {
          return {
            verified: false,
            code: "REMOVE_ADS_NOT_OWNED",
            reason: "Remove Ads Pass is required for ad-free 2x debrief bonus.",
          };
        }

        if (claimSnap.exists) {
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
          atomCores: (wallet.atomCores || 0) + coresToGrant,
          updatedAtMs: nowMs,
        };
        tx.set(claimRef, { runId, coresAwarded: coresToGrant, claimedAtMs: nowMs });
        tx.set(walletRef, nextWallet, { merge: true });
        return {
          verified: true,
          code: "BONUS_GRANTED",
          duplicate: false,
          coresAwarded: coresToGrant,
          message: `Remove Ads Pass verified — +${coresToGrant} Atom Cores credited.`,
          wallet: nextWallet,
        };
      });
    },

    async spendCoresForPack({ uid, packId, pack, nowMs }) {
      return db.runTransaction(async (tx) => {
        const walletRef = db.collection("users").doc(uid).collection("monetization").doc("wallet");
        const walletSnap = await tx.get(walletRef);
        const wallet = walletSnap.exists ? walletSnap.data() : { atomCores: 0, bonusDraftRerolls: 0 };
        if ((wallet.atomCores || 0) < pack.cost) {
          return { verified: false, code: "INSUFFICIENT_CORES", reason: "Insufficient Atom Cores." };
        }
        const nextWallet = {
          ...wallet,
          atomCores: (wallet.atomCores || 0) - pack.cost,
          bonusDraftRerolls: (wallet.bonusDraftRerolls || 0) + (pack.bonusDraftRerolls || 0),
          updatedAtMs: nowMs,
        };
        tx.set(walletRef, nextWallet, { merge: true });
        return {
          verified: true,
          code: "FULFILLED",
          packId,
          alloyGranted: pack.alloyGranted || 0,
          bonusDraftRerollsGranted: pack.bonusDraftRerolls || 0,
          message:
            pack.alloyGranted > 0
              ? `Pack fulfilled: +${pack.alloyGranted} Hangar Alloy synced.`
              : `Pack fulfilled: +${pack.bonusDraftRerolls} Draft Rerolls synced.`,
          wallet: nextWallet,
        };
      });
    },

    async spendCoresForItem({ uid, itemId, sku, nowMs }) {
      return db.runTransaction(async (tx) => {
        const walletRef = db.collection("users").doc(uid).collection("monetization").doc("wallet");
        const walletSnap = await tx.get(walletRef);
        const wallet = walletSnap.exists ? walletSnap.data() : { atomCores: 0, bonusDraftRerolls: 0 };
        if ((wallet.atomCores || 0) < sku.cost) {
          return { verified: false, code: "INSUFFICIENT_CORES", reason: "Insufficient Atom Cores." };
        }
        const nextWallet = {
          ...wallet,
          atomCores: (wallet.atomCores || 0) - sku.cost,
          bonusDraftRerolls: (wallet.bonusDraftRerolls || 0) + (sku.bonusDraftRerolls || 0),
          updatedAtMs: nowMs,
        };
        tx.set(walletRef, nextWallet, { merge: true });
        return {
          verified: true,
          code: "PURCHASED",
          itemId,
          alloyGranted: sku.alloyGranted || 0,
          bonusDraftRerollsGranted: sku.bonusDraftRerolls || 0,
          bonusRerollsGranted: sku.bonusDraftRerolls || 0,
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
      if (packageName !== EXPECTED_PACKAGE_NAME) {
        throw new Error("Package name does not match the authoritative application ID.");
      }
      const res = await publisher.purchases.products.get({
        packageName: EXPECTED_PACKAGE_NAME,
        productId,
        token: purchaseToken,
      });
      return res.data;
    },
    async acknowledgeProductPurchase({ packageName, productId, purchaseToken }) {
      if (packageName !== EXPECTED_PACKAGE_NAME) {
        throw new Error("Package name does not match the authoritative application ID.");
      }
      await publisher.purchases.products.acknowledge({
        packageName: EXPECTED_PACKAGE_NAME,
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
    if (packageName !== EXPECTED_PACKAGE_NAME) {
      return {
        verified: false,
        code: "INVALID_PACKAGE_NAME",
        reason: "Package name does not match the authoritative application ID.",
      };
    }
    const store = createFirestoreStore();
    const playApi = createPlayDeveloperApi(PLAY_PUBLISHER_SA_JSON.value());
    return verifyPlayPurchase({
      uid: request.auth.uid,
      packageName: EXPECTED_PACKAGE_NAME,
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
  const { itemId, skinId } = request.data || {};
  return spendAtomCores({
    uid: request.auth.uid,
    itemId: itemId || skinId,
    skinId,
    store: createFirestoreStore(),
  });
});

exports.claimRunDebriefCores = onCall({ enforceAppCheck: true }, async (request) => {
  if (!request.auth) {
    throw new HttpsError("unauthenticated", "Firebase Auth ID token is required.");
  }
  const { runId, wave, kills, bossesDefeated } = request.data || {};
  return claimRunDebriefCores({
    uid: request.auth.uid,
    runId,
    wave,
    kills,
    bossesDefeated,
    store: createFirestoreStore(),
  });
});

exports.claimRemoveAdsDoubleCores = onCall({ enforceAppCheck: true }, async (request) => {
  if (!request.auth) {
    throw new HttpsError("unauthenticated", "Firebase Auth ID token is required.");
  }
  const { runId, baseDebriefCores } = request.data || {};
  return claimRemoveAdsDoubleCores({
    uid: request.auth.uid,
    runId,
    baseDebriefCores,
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

exports.consumeBonusDraftReroll = onCall({ enforceAppCheck: true }, async (request) => {
  if (!request.auth) {
    throw new HttpsError("unauthenticated", "Firebase Auth ID token is required.");
  }
  const { runId, wave, draftStep } = request.data || {};
  return consumeBonusDraftReroll({
    uid: request.auth.uid,
    runId,
    wave,
    draftStep,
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

    if (req.query !== undefined) {
      const rawQueryObj = req.query && typeof req.query === "object" ? req.query : {};
      const isMissingOrBlank = (val) =>
        val === undefined || val === null || (typeof val === "string" && val.trim().length === 0);
      if (
        isMissingOrBlank(rawQueryObj.signature) ||
        isMissingOrBlank(rawQueryObj.key_id) ||
        isMissingOrBlank(rawQueryObj.transaction_id) ||
        isMissingOrBlank(rawQueryObj.user_id)
      ) {
        res.status(400).json({
          verified: false,
          code: "MISSING_PARAMETERS",
          reason: "Missing required AdMob SSV parameters.",
        });
        return;
      }

      const normalized = normalizeSsvQuery(req.query);
      if (!normalized.valid) {
        res.status(400).json({
          verified: false,
          code: "INVALID_PARAMETERS",
          reason: normalized.reason,
        });
        return;
      }
      const { transaction_id: qTxId, user_id: qUid } = normalized.query;
      if ((qUid !== undefined && !isValidFirestoreDocId(qUid)) || (qTxId !== undefined && !isValidFirestoreDocId(qTxId))) {
        res.status(400).json({
          verified: false,
          code: "INVALID_PARAMETERS",
          reason: "Invalid AdMob SSV user_id or transaction_id.",
        });
        return;
      }
    }

    const requestUrl =
      typeof req.originalUrl === "string"
        ? req.originalUrl
        : typeof req.url === "string"
          ? req.url
          : "";
    const rawQueryString = extractRawQueryString(requestUrl);
    const parsedQuery = parseAdmobSsvQuery(rawQueryString);
    if (!parsedQuery.ok) {
      res.status(400).json({
        verified: false,
        code: parsedQuery.code,
        reason: parsedQuery.reason,
      });
      return;
    }

    const signedPreview = new URLSearchParams(parsedQuery.signedContent);
    const previewUid = signedPreview.get("user_id");
    const previewTxId = signedPreview.get("transaction_id");
    if (!isNonEmptyString(previewUid) || !isNonEmptyString(previewTxId)) {
      res.status(400).json({
        verified: false,
        code: "MISSING_PARAMETERS",
        reason: "Missing required AdMob SSV parameters.",
      });
      return;
    }
    if (!isValidFirestoreDocId(previewUid) || !isValidFirestoreDocId(previewTxId)) {
      res.status(400).json({
        verified: false,
        code: "INVALID_PARAMETERS",
        reason: "Invalid AdMob SSV user_id or transaction_id.",
      });
      return;
    }

    const publicKeyPem = await getAdmobVerifierKey(parsedQuery.keyId);

    const result = await handleAdmobSsvCallback({
      rawQueryString,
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
