const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_123";
const BOB_UID = "bob_uid_456";
const EVE_UID = "eve_uid_789";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

const SAMPLE_HASH =
  "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855";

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

test("Unauthenticated users are denied across all collections", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("contracts").get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).get());
  await assertFails(unauth.collection("invites").doc("ETQ999AA").get());
});

test("User profiles are strictly owner-only", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "أحمد علي",
      email: "ahmed@example.com",
      verificationStatus: "unverified",
      createdAt: past,
      updatedAt: past,
    })
  );

  // Update verification status by owner succeeds
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).update({
      verificationStatus: "verified_id_selfie",
      verificationIdHash: SAMPLE_HASH,
      verifiedAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Cross-user read or write is denied
  await assertFails(bob.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bob.collection("users").doc(ALICE_UID).update({
      verificationStatus: "unverified",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Contract lifecycle: create, invite lookup, join, attach, sign, lock, complete", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const eve = testEnv.authenticatedContext(EVE_UID).firestore();
  const t1 = new Date(Date.now() - 10000);
  const contractId = "contract_001";
  const inviteCode = "ETQ49X2K";

  // 1. Alice creates a draft contract
  await assertSucceeds(
    alice
      .collection("contracts")
      .doc(contractId)
      .set({
        creatorId: ALICE_UID,
        creatorName: "أحمد",
        creatorEmail: "ahmed@example.com",
        memberUids: [ALICE_UID],
        inviteCode,
        invitedPartyName: "سارة",
        contractType: "PROMISSORY_NOTE",
        title: "كمبيالة استرداد قرض",
        terms: "أتعهد بسداد المبلغ في الموعد المحدد.",
        amount: 5000,
        currency: "جنيه",
        dueDate: "2026-12-30",
        status: "DRAFT",
        snapshotHash: SAMPLE_HASH,
        attachmentCount: 0,
        signatureCount: 0,
        createdAt: t1,
        updatedAt: t1,
      })
  );

  // Extra @DocumentId 'id' field must fail
  await assertFails(
    alice
      .collection("contracts")
      .doc("contract_bad_id")
      .set({
        id: "contract_bad_id",
        creatorId: ALICE_UID,
        creatorName: "أحمد",
        creatorEmail: "ahmed@example.com",
        memberUids: [ALICE_UID],
        inviteCode: "ETQ11111",
        contractType: "GENERAL",
        title: "bad",
        terms: "",
        currency: "جنيه",
        status: "DRAFT",
        snapshotHash: SAMPLE_HASH,
        attachmentCount: 0,
        signatureCount: 0,
        createdAt: t1,
        updatedAt: t1,
      })
  );

  // 2. Alice publishes secret invite code
  await assertSucceeds(
    alice.collection("invites").doc(inviteCode).set({
      contractId,
      creatorId: ALICE_UID,
      creatorName: "أحمد",
      contractTitle: "كمبيالة استرداد قرض",
      contractType: "PROMISSORY_NOTE",
      status: "OPEN",
      createdAt: t1,
    })
  );

  // Invites cannot be listed
  await assertFails(bob.collection("invites").get());

  // Unfiltered contracts query must fail; filtered query by memberUids succeeds
  await assertFails(alice.collection("contracts").get());
  await assertSucceeds(
    alice.collection("contracts").where("memberUids", "array-contains", ALICE_UID).get()
  );

  // Bob is not a member yet so cannot read contract directly
  await assertFails(bob.collection("contracts").doc(contractId).get());

  // 3. Bob looks up exact secret invite code, then joins contract
  await assertSucceeds(bob.collection("invites").doc(inviteCode).get());
  await assertSucceeds(
    bob
      .collection("contracts")
      .doc(contractId)
      .update({
        memberUids: [ALICE_UID, BOB_UID],
        status: "PENDING_APPROVALS",
        updatedAt: new Date(Date.now() - 4000),
      })
  );

  // Now Bob can read the contract, Eve still cannot
  await assertSucceeds(bob.collection("contracts").doc(contractId).get());
  await assertFails(eve.collection("contracts").doc(contractId).get());

  // 4. Alice attaches a document photo metadata
  await assertSucceeds(
    alice
      .collection("contracts")
      .doc(contractId)
      .collection("attachments")
      .doc("att_1")
      .set({
        uploadedByUid: ALICE_UID,
        uploadedByName: "أحمد",
        memberUids: [ALICE_UID, BOB_UID],
        fileName: "receipt.jpg",
        mimeType: "image/jpeg",
        sizeBytes: 24500,
        sha256Hash: SAMPLE_HASH,
        createdAt: new Date(Date.now() - 3500),
      })
  );

  await assertSucceeds(
    alice.collection("contracts").doc(contractId).update({
      attachmentCount: 1,
      updatedAt: new Date(Date.now() - 3400),
    })
  );

  // 5. Alice & Bob sign the contract
  await assertSucceeds(
    alice
      .collection("contracts")
      .doc(contractId)
      .collection("signatures")
      .doc(ALICE_UID)
      .set({
        userId: ALICE_UID,
        memberUids: [ALICE_UID, BOB_UID],
        signerName: "أحمد",
        signerEmail: "ahmed@example.com",
        role: "CREATOR",
        signatureSvgPath: "M 10 10 L 40 40",
        deviceModel: "Pixel 9",
        verificationStatus: "verified_id_selfie",
        verificationProofHash: SAMPLE_HASH,
        contractHashAtSigning: SAMPLE_HASH,
        acceptedTerms: true,
        signedAt: new Date(Date.now() - 3000),
      })
  );

  await assertSucceeds(
    alice.collection("contracts").doc(contractId).update({
      signatureCount: 1,
      status: "PENDING_APPROVALS",
      updatedAt: new Date(Date.now() - 2900),
    })
  );

  // Once signed by someone, creator cannot edit terms anymore!
  await assertFails(
    alice.collection("contracts").doc(contractId).update({
      amount: 99999,
      updatedAt: new Date(Date.now() - 2800),
    })
  );

  // Bob signs and locks contract as SIGNED
  await assertSucceeds(
    bob
      .collection("contracts")
      .doc(contractId)
      .collection("signatures")
      .doc(BOB_UID)
      .set({
        userId: BOB_UID,
        memberUids: [ALICE_UID, BOB_UID],
        signerName: "سارة",
        signerEmail: "sara@example.com",
        role: "COUNTERPARTY",
        signatureSvgPath: "M 5 5 L 55 20",
        deviceModel: "Galaxy S25",
        verificationStatus: "google_verified",
        contractHashAtSigning: SAMPLE_HASH,
        acceptedTerms: true,
        signedAt: new Date(Date.now() - 2000),
      })
  );

  // Signatures are immutable
  await assertFails(
    bob
      .collection("contracts")
      .doc(contractId)
      .collection("signatures")
      .doc(BOB_UID)
      .delete()
  );

  await assertSucceeds(
    bob.collection("contracts").doc(contractId).update({
      signatureCount: 2,
      status: "SIGNED",
      updatedAt: new Date(Date.now() - 1900),
    })
  );

  // Audit log is append-only
  await assertSucceeds(
    bob
      .collection("contracts")
      .doc(contractId)
      .collection("auditLogs")
      .doc("log_1")
      .set({
        actorUid: BOB_UID,
        actorName: "سارة",
        memberUids: [ALICE_UID, BOB_UID],
        action: "SIGNED",
        summary: "تم توقيع الطرف الثاني",
        snapshotHash: SAMPLE_HASH,
        deviceInfo: "Galaxy S25",
        createdAt: new Date(Date.now() - 1500),
      })
  );

  await assertFails(
    bob
      .collection("contracts")
      .doc(contractId)
      .collection("auditLogs")
      .doc("log_1")
      .delete()
  );

  // Transition SIGNED -> COMPLETED
  await assertSucceeds(
    alice.collection("contracts").doc(contractId).update({
      status: "COMPLETED",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Terminal COMPLETED state locks all further updates
  await assertFails(
    alice.collection("contracts").doc(contractId).update({
      status: "DRAFT",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Creator can sync memberUids across prior subcollection docs when counterparty joins", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const t1 = new Date(Date.now() - 10000);
  const contractId = "contract_sync_001";

  await assertSucceeds(
    alice.collection("contracts").doc(contractId).set({
      creatorId: ALICE_UID,
      creatorName: "أحمد",
      creatorEmail: "ahmed@example.com",
      memberUids: [ALICE_UID],
      inviteCode: "ETQSYNC1",
      contractType: "LOAN",
      title: "سلفة مع مرفق مسبق",
      terms: "بنود واضحة",
      currency: "جنيه",
      status: "PENDING_APPROVALS",
      snapshotHash: SAMPLE_HASH,
      attachmentCount: 0,
      signatureCount: 0,
      createdAt: t1,
      updatedAt: t1,
    })
  );

  await assertSucceeds(
    alice.collection("contracts").doc(contractId).collection("auditLogs").doc("log_pre").set({
      actorUid: ALICE_UID,
      actorName: "أحمد",
      memberUids: [ALICE_UID],
      action: "CREATED",
      summary: "تم الإنشاء",
      snapshotHash: SAMPLE_HASH,
      deviceInfo: "Pixel 9",
      createdAt: t1,
    })
  );

  await assertSucceeds(
    bob.collection("contracts").doc(contractId).update({
      memberUids: [ALICE_UID, BOB_UID],
      status: "PENDING_APPROVALS",
      updatedAt: new Date(Date.now() - 2000),
    })
  );

  // Creator can sync memberUids on pre-existing auditLog
  await assertSucceeds(
    alice.collection("contracts").doc(contractId).collection("auditLogs").doc("log_pre").update({
      memberUids: [ALICE_UID, BOB_UID],
    })
  );

  // Counterparty cannot arbitrarily tamper with auditLog summary or delete it
  await assertFails(
    bob.collection("contracts").doc(contractId).collection("auditLogs").doc("log_pre").update({
      summary: "تعديل غير مصرح",
    })
  );

  // Now Bob can list/read the synced audit log
  await assertSucceeds(
    bob.collection("contracts").doc(contractId).collection("auditLogs").where("memberUids", "array-contains", BOB_UID).get()
  );
});

test("Bilateral shared spaces isolate members and group past and future contracts", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const eve = testEnv.authenticatedContext(EVE_UID).firestore();
  const t1 = new Date(Date.now() - 10000);
  const spaceId = `${ALICE_UID}_${BOB_UID}`;

  // Alice and Bob create their bilateral shared space
  await assertSucceeds(
    bob.collection("spaces").doc(spaceId).set({
      memberUids: [ALICE_UID, BOB_UID],
      title: "مساحة أحمد و سارة",
      partyNames: ["أحمد", "سارة"],
      partyEmails: ["ahmed@example.com", "sara@example.com"],
      lastContractTitle: "عقد أول",
      createdAt: t1,
      updatedAt: t1,
    })
  );

  // Eve cannot read or list Alice & Bob's shared space
  await assertFails(eve.collection("spaces").doc(spaceId).get());
  await assertFails(
    eve.collection("spaces").where("memberUids", "array-contains", ALICE_UID).get()
  );

  // Future contract created directly inside the verified shared space for both parties succeeds
  await assertSucceeds(
    alice.collection("contracts").doc("future_contract_1").set({
      creatorId: ALICE_UID,
      creatorName: "أحمد",
      creatorEmail: "ahmed@example.com",
      memberUids: [ALICE_UID, BOB_UID],
      spaceId,
      inviteCode: "ETQFUT01",
      invitedPartyName: "سارة",
      requirePhoneVerification: true,
      contractType: "PROMISSORY_NOTE",
      title: "كمبيالة جديدة داخل المساحة",
      terms: "بنود الكمبيالة",
      amount: 3000,
      currency: "جنيه",
      status: "PENDING_APPROVALS",
      snapshotHash: SAMPLE_HASH,
      attachmentCount: 0,
      signatureCount: 0,
      createdAt: t1,
      updatedAt: t1,
    })
  );

  // Bob immediately sees the future contract
  await assertSucceeds(bob.collection("contracts").doc("future_contract_1").get());
  await assertFails(eve.collection("contracts").doc("future_contract_1").get());
});


