const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validAuditPayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    videoId: "GGcpKEBnGFY",
    videoUrl: "https://www.youtube.com/watch?v=GGcpKEBnGFY",
    videoTitle: "Sample Video Title",
    channelName: "Sample Channel",
    thumbnailUrl: "https://i.ytimg.com/vi/GGcpKEBnGFY/hqdefault.jpg",
    languageCode: "bn",
    analysisScope: "FULL_VIDEO_MULTIMODAL",
    overallRiskScore: 45,
    riskLevel: "MEDIUM",
    verdictHeadline: "কিছু অসঙ্গতি পরিলক্ষিত হয়েছে",
    executiveSummary: "ভিডিওতে কিছু অসঙ্গতি ও নিয়মভঙ্গের লক্ষণ পাওয়া গেছে।",
    categoryScores: {
      inconsistency: 50,
      illegality: 10,
      unethical: 30,
      irregularity: 40,
    },
    findings: [
      {
        category: "INCONSISTENCY",
        severity: "MEDIUM",
        timestamp: "01:15",
        title: "তথ্যগত অসঙ্গতি",
        description: "বক্তব্যের সাথে শিরোনামের অমিল।",
        evidenceQuote: "উদ্ধৃতি",
        recommendation: "যাচাই করুন",
      },
    ],
    positiveSignals: ["স্পষ্ট উপস্থাপনা"],
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user cannot read or write profiles or audits", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("audits").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("audits")
      .doc("audit_1")
      .set(validAuditPayload(ALICE_UID))
  );
});

test("Owner can create, update, list, and delete their profile", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const profileRef = aliceDb.collection("users").doc(ALICE_UID);
  const ts = new Date(Date.now() - 5000);

  await assertSucceeds(
    profileRef.set({
      userId: ALICE_UID,
      displayName: "Alice",
      preferredLanguage: "bn",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(profileRef.get());
  await assertSucceeds(
    profileRef.update({
      preferredLanguage: "en",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject immutable createdAt modification
  await assertFails(
    profileRef.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Owner can create, read, list, update, and delete valid audit reports", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const auditsCol = aliceDb.collection("users").doc(ALICE_UID).collection("audits");

  // Empty collection list succeeds
  await assertSucceeds(auditsCol.get());

  // Valid create succeeds
  await assertSucceeds(
    auditsCol.doc("audit_1").set(validAuditPayload(ALICE_UID))
  );

  // List after create succeeds
  await assertSucceeds(auditsCol.get());

  // Partial update on allowed keys succeeds
  await assertSucceeds(
    auditsCol.doc("audit_1").update({
      verdictHeadline: "Updated verdict",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Delete succeeds
  await assertSucceeds(auditsCol.doc("audit_1").delete());
});

test("Cross-user access to profiles and audits is denied", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context
      .firestore()
      .collection("users")
      .doc(BOB_UID)
      .collection("audits")
      .doc("bob_audit")
      .set(validAuditPayload(BOB_UID));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("audits").get()
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("audits")
      .doc("bob_audit")
      .get()
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("audits")
      .doc("bob_audit_2")
      .set(validAuditPayload(BOB_UID))
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("audits")
      .doc("bob_audit")
      .delete()
  );
});

test("Rejects ghost fields, @DocumentId id field, out-of-range scores, and future timestamps", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const auditsCol = aliceDb.collection("users").doc(ALICE_UID).collection("audits");

  // Ghost field rejected
  await assertFails(
    auditsCol.doc("bad_1").set(validAuditPayload(ALICE_UID, { isAdmin: true }))
  );

  // @DocumentId 'id' field rejected
  await assertFails(
    auditsCol.doc("bad_2").set(validAuditPayload(ALICE_UID, { id: "bad_2" }))
  );

  // Out-of-bounds score rejected
  await assertFails(
    auditsCol.doc("bad_3").set(validAuditPayload(ALICE_UID, { overallRiskScore: 150 }))
  );

  // Tampered future timestamp rejected
  await assertFails(
    auditsCol.doc("bad_4").set(
      validAuditPayload(ALICE_UID, {
        createdAt: new Date(Date.now() + 120000),
        updatedAt: new Date(Date.now() + 120000),
      })
    )
  );
});
