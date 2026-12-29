const functions = require("firebase-functions");
const admin = require("firebase-admin");
admin.initializeApp();

const db = admin.firestore();

/**
 * Cloud Function triggered on new anonymized contribution creation.
 * Securely deduplicates by invoiceHash, aggregates metrics, and updates shop_trust_aggregates.
 */
exports.aggregateContribution = functions.firestore
  .document("contributions/{invoiceHash}")
  .onCreate(async (snap, context) => {
    const data = snap.data();
    const gstin = data.gstin;
    const userId = data.user_id;
    const hasRateMismatch = data.has_rate_mismatch === true;
    const hasGstinIssue = data.has_gstin_issue === true;
    const hasCalcInconsistency = data.has_calc_inconsistency === true;
    const hasNoIssues = !hasRateMismatch && !hasGstinIssue && !hasCalcInconsistency;

    const aggregateRef = db.collection("shop_trust_aggregates").document(gstin);

    await db.runTransaction(async (transaction) => {
      const doc = await transaction.get(aggregateRef);
      const currentDate = new Date().toISOString().split("T")[0];

      if (!doc.exists) {
        transaction.set(aggregateRef, {
          gstin: gstin,
          total_bills_checked: 1,
          bills_with_no_issues: hasNoIssues ? 1 : 0,
          bills_with_possible_rate_mismatch: hasRateMismatch ? 1 : 0,
          gstin_status_issues: hasGstinIssue ? 1 : 0,
          calculation_inconsistencies: hasCalcInconsistency ? 1 : 0,
          last_checked_date: currentDate,
          distinct_users_count: 1,
          users_set: [userId],
          has_active_dispute: false
        });
      } else {
        const currentData = doc.data();
        const usersSet = currentData.users_set || [];
        const isNewUser = !usersSet.includes(userId);
        if (isNewUser) {
          usersSet.push(userId);
        }

        transaction.update(aggregateRef, {
          total_bills_checked: admin.firestore.FieldValue.increment(1),
          bills_with_no_issues: admin.firestore.FieldValue.increment(hasNoIssues ? 1 : 0),
          bills_with_possible_rate_mismatch: admin.firestore.FieldValue.increment(hasRateMismatch ? 1 : 0),
          gstin_status_issues: admin.firestore.FieldValue.increment(hasGstinIssue ? 1 : 0),
          calculation_inconsistencies: admin.firestore.FieldValue.increment(hasCalcInconsistency ? 1 : 0),
          last_checked_date: currentDate,
          distinct_users_count: usersSet.length,
          users_set: usersSet
        });
      }
    });
  });
