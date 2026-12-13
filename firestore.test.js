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
const SECURE_TEST_INVITE = "ABCDEFGHJKLMNPQRSTUVWXYZ";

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

  // Client cannot directly self-upgrade to verified_id_selfie or set verifiedAt
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      verificationStatus: "verified_id_selfie",
      verificationIdHash: SAMPLE_HASH,
      verifiedAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Client cannot directly update verificationStatus, verificationIdHash, or verifiedAt (Worker-only)
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      verificationStatus: "pending_review",
      verificationIdHash: SAMPLE_HASH,
      updatedAt: new Date(Date.now() - 1500),
    })
  );
  // Client CAN update permitted profile/consent metadata
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).update({
      displayName: "أحمد علي (محدث)",
      privacyConsentAccepted: true,
      privacyConsentVersion: "v1",
      updatedAt: new Date(Date.now() - 1200),
    })
  );
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(ALICE_UID).update({
      verificationStatus: "verified_id_selfie",
      verifiedAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    });
  });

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
  const inviteCode = SECURE_TEST_INVITE;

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
        inviteCode: SECURE_TEST_INVITE,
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

  // 3. Bob cannot use the client as an invite lookup oracle or join directly.
  // The trusted Worker performs lookup and membership update after validation.
  await assertFails(bob.collection("invites").doc(inviteCode).get());
  await assertFails(
    bob
      .collection("contracts")
      .doc(contractId)
      .update({
        memberUids: [ALICE_UID, BOB_UID],
        status: "PENDING_APPROVALS",
        updatedAt: new Date(Date.now() - 4000),
      })
  );
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("contracts").doc(contractId).update({
      memberUids: [ALICE_UID, BOB_UID],
      status: "PENDING_APPROVALS",
      updatedAt: new Date(Date.now() - 4000),
    });
  });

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
        extractedText: "Payment Receipt Amount 5000 EGP Ref #1024",
        createdAt: new Date(Date.now() - 3500),
      })
  );

  await assertSucceeds(
    alice.collection("contracts").doc(contractId).update({
      attachmentCount: 1,
      attachmentHashes: [SAMPLE_HASH],
      snapshotHash: "b".repeat(64),
      version: 2,
      signatureCount: 0,
      updatedAt: new Date(Date.now() - 3400),
    })
  );

  // 5. Phase 4 Zero-Trust Gate: Direct client writes to approvals, signatures, signatureCount, SIGNED, and COMPLETED MUST FAIL
  await assertFails(
    alice
      .collection("contracts")
      .doc(contractId)
      .collection("approvals")
      .doc(`${ALICE_UID}_v1`)
      .set({
        contractId,
        uid: ALICE_UID,
        approverName: "أحمد",
        snapshotHash: SAMPLE_HASH,
        version: 1,
        attachmentHashes: [],
        authMethod: "WEBAUTHN_PASSKEY",
        status: "ACTIVE",
        approvedAtMs: Date.now() - 3100,
      })
  );

  await assertFails(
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
        signatureHash: SAMPLE_HASH,
        deviceModel: "Pixel 9",
        verificationStatus: "google_verified",
        contractHashAtSigning: SAMPLE_HASH,
        acceptedTerms: true,
        signedAt: new Date(Date.now() - 3000),
      })
  );

  await assertFails(
    alice.collection("contracts").doc(contractId).update({
      signatureCount: 1,
      status: "PENDING_APPROVALS",
      updatedAt: new Date(Date.now() - 2900),
    })
  );

  // Trusted Worker (via service account / admin) writes authoritative approvals, signatures, and signatureCount = 1
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "أحمد",
      email: "ahmed@example.com",
      verificationStatus: "verified_id_selfie",
      verifiedAt: new Date(Date.now() - 5000),
      createdAt: t1,
      updatedAt: t1,
    });
    await db.collection("contracts").doc(contractId).collection("approvals").doc(`${ALICE_UID}_v1`).set({
      contractId,
      uid: ALICE_UID,
      approverName: "أحمد",
      snapshotHash: SAMPLE_HASH,
      version: 1,
      attachmentHashes: [],
      authMethod: "WEBAUTHN_PASSKEY",
      status: "ACTIVE",
      approvedAtMs: Date.now() - 3100,
    });
    await db.collection("contracts").doc(contractId).collection("signatures").doc(ALICE_UID).set({
      userId: ALICE_UID,
      memberUids: [ALICE_UID, BOB_UID],
      signerName: "أحمد",
      signerEmail: "ahmed@example.com",
      role: "CREATOR",
      signatureSvgPath: "M 10 10 L 40 40",
      signatureHash: SAMPLE_HASH,
      deviceModel: "Pixel 9",
      verificationStatus: "verified_id_selfie",
      contractHashAtSigning: SAMPLE_HASH,
      acceptedTerms: true,
      signedAt: new Date(Date.now() - 3000),
    });
    await db.collection("contracts").doc(contractId).update({
      signatureCount: 1,
      status: "PENDING_APPROVALS",
      updatedAt: new Date(Date.now() - 2900),
    });
  });

  // Members CAN read authoritative approvals & signatures
  await assertSucceeds(bob.collection("contracts").doc(contractId).collection("approvals").doc(`${ALICE_UID}_v1`).get());
  await assertSucceeds(bob.collection("contracts").doc(contractId).collection("signatures").doc(ALICE_UID).get());

  // Once signed by someone, creator cannot edit terms anymore!
  await assertFails(
    alice.collection("contracts").doc(contractId).update({
      amount: 99999,
      updatedAt: new Date(Date.now() - 2800),
    })
  );

  // Worker records Bob's approval & signature and atomically locks contract as SIGNED
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("contracts").doc(contractId).collection("approvals").doc(`${BOB_UID}_v1`).set({
      contractId,
      uid: BOB_UID,
      approverName: "سارة",
      snapshotHash: SAMPLE_HASH,
      version: 1,
      attachmentHashes: [],
      authMethod: "SERVER_TOTP",
      status: "ACTIVE",
      approvedAtMs: Date.now() - 2100,
    });
    await db.collection("contracts").doc(contractId).collection("signatures").doc(BOB_UID).set({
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
    });
    await db.collection("contracts").doc(contractId).update({
      signatureCount: 2,
      status: "SIGNED",
      updatedAt: new Date(Date.now() - 1900),
    });
  });

  // Signatures are immutable by clients
  await assertFails(
    bob
      .collection("contracts")
      .doc(contractId)
      .collection("signatures")
      .doc(BOB_UID)
      .delete()
  );

  // Clients cannot write to legacy auditLogs, trustedAuditLogs, or spoof SIGNED/LOCKED/COMPLETED in clientActivityLogs
  await assertFails(
    bob
      .collection("contracts")
      .doc(contractId)
      .collection("auditLogs")
      .doc("log_legacy_forged")
      .set({
        actorUid: BOB_UID,
        actorName: "سارة",
        memberUids: [ALICE_UID, BOB_UID],
        action: "SIGNED",
        summary: "محاولة تزوير",
        snapshotHash: SAMPLE_HASH,
        deviceInfo: "Galaxy S25",
        createdAt: new Date(Date.now() - 1500),
      })
  );
  await assertFails(
    bob
      .collection("contracts")
      .doc(contractId)
      .collection("trustedAuditLogs")
      .doc("log_trusted_forged")
      .set({
        actorUid: BOB_UID,
        actorName: "سارة",
        memberUids: [ALICE_UID, BOB_UID],
        action: "SIGNED",
        summary: "محاولة تزوير سجل موثق",
        snapshotHash: SAMPLE_HASH,
        deviceInfo: "Galaxy S25",
        createdAt: new Date(Date.now() - 1500),
      })
  );
  await assertFails(
    bob
      .collection("contracts")
      .doc(contractId)
      .collection("clientActivityLogs")
      .doc("log_spoof_signed")
      .set({
        actorUid: BOB_UID,
        actorName: "سارة",
        memberUids: [ALICE_UID, BOB_UID],
        action: "SIGNED",
        summary: "محاولة ادعاء التوقيع من الجهاز",
        snapshotHash: SAMPLE_HASH,
        deviceInfo: "Galaxy S25",
        trustSource: "CLIENT_REPORTED",
        createdAt: new Date(Date.now() - 1500),
      })
  );

  // Client activity logs only accept non-authoritative client actions & are append-only
  await assertSucceeds(
    bob
      .collection("contracts")
      .doc(contractId)
      .collection("clientActivityLogs")
      .doc("log_1")
      .set({
        actorUid: BOB_UID,
        actorName: "سارة",
        memberUids: [ALICE_UID, BOB_UID],
        action: "ATTACHMENT_ADDED",
        summary: "تم إرفاق مستند مساند",
        snapshotHash: SAMPLE_HASH,
        deviceInfo: "Galaxy S25",
        trustSource: "CLIENT_REPORTED",
        createdAt: new Date(Date.now() - 1500),
      })
  );

  await assertFails(
    bob
      .collection("contracts")
      .doc(contractId)
      .collection("clientActivityLogs")
      .doc("log_1")
      .delete()
  );

  // Client cannot directly transition SIGNED -> COMPLETED (Worker-only via /complete)
  await assertFails(
    alice.collection("contracts").doc(contractId).update({
      status: "COMPLETED",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("contracts").doc(contractId).update({
      status: "COMPLETED",
      updatedAt: new Date(Date.now() - 1000),
    });
  });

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
      inviteCode: SECURE_TEST_INVITE,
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
    alice.collection("contracts").doc(contractId).collection("clientActivityLogs").doc("log_pre").set({
      actorUid: ALICE_UID,
      actorName: "أحمد",
      memberUids: [ALICE_UID],
      action: "CREATED",
      summary: "تم الإنشاء",
      snapshotHash: SAMPLE_HASH,
      deviceInfo: "Pixel 9",
      trustSource: "CLIENT_REPORTED",
      createdAt: t1,
    })
  );

  // Seed legacy auditLogs record (remains readable without deleting/migrating old data)
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("contracts").doc(contractId).collection("auditLogs").doc("legacy_log_1").set({
      actorUid: ALICE_UID,
      actorName: "أحمد",
      memberUids: [ALICE_UID, BOB_UID],
      action: "CREATED",
      summary: "سجل تاريخي قديم",
      snapshotHash: SAMPLE_HASH,
      deviceInfo: "Pixel 8",
      createdAt: t1,
    });
  });

  await assertFails(
    bob.collection("contracts").doc(contractId).update({
      memberUids: [ALICE_UID, BOB_UID],
      status: "PENDING_APPROVALS",
      updatedAt: new Date(Date.now() - 2000),
    })
  );
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("contracts").doc(contractId).update({
      memberUids: [ALICE_UID, BOB_UID],
      status: "PENDING_APPROVALS",
      updatedAt: new Date(Date.now() - 2000),
    });
  });

  // Client activity logs are append-only/immutable even for creator (no post-create update or delete)
  await assertFails(
    alice.collection("contracts").doc(contractId).collection("clientActivityLogs").doc("log_pre").update({
      memberUids: [ALICE_UID, BOB_UID],
    })
  );
  await assertFails(
    alice.collection("contracts").doc(contractId).collection("clientActivityLogs").doc("log_pre").delete()
  );

  // Counterparty cannot arbitrarily tamper with clientActivityLogs summary or delete it
  await assertFails(
    bob.collection("contracts").doc(contractId).collection("clientActivityLogs").doc("log_pre").update({
      summary: "تعديل غير مصرح",
    })
  );
  await assertFails(
    bob.collection("contracts").doc(contractId).collection("clientActivityLogs").doc("log_pre").delete()
  );

  // Now Bob can list/read pre-join clientActivityLogs via contract membership as well as historical legacy auditLogs
  await assertSucceeds(
    bob.collection("contracts").doc(contractId).collection("clientActivityLogs").get()
  );
  await assertSucceeds(
    bob.collection("contracts").doc(contractId).collection("auditLogs").where("memberUids", "array-contains", BOB_UID).get()
  );
});

test("Bilateral shared spaces isolate members, enforce canonical ID, and hold documents, contracts & payment memos", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID, { email: "ahmed@example.com" }).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID, { email: "sara@example.com", email_verified: true }).firestore();
  const eve = testEnv.authenticatedContext(EVE_UID, { email: "eve@example.com" }).firestore();
  const t1 = new Date(Date.now() - 10000);
  const spaceId = `${ALICE_UID}_${BOB_UID}`;

  // The trusted join has already established both contract members.
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("contracts").doc("space_source").set({
      memberUids: [ALICE_UID, BOB_UID]
    });
  });

  // Non-canonical spaceId (not sorted pair uidA_uidB) must be rejected
  await assertFails(
    bob.collection("spaces").doc("custom_random_space").set({
      memberUids: [ALICE_UID, BOB_UID],
      title: "مساحة غير قياسية",
      partyNames: ["أحمد", "سارة"],
      partyEmails: ["ahmed@example.com", "sara@example.com"],
      createdAt: t1,
      updatedAt: t1,
    })
  );

  // Alice and Bob create their bilateral shared space using canonical sorted ID
  await assertSucceeds(
    bob.collection("spaces").doc(spaceId).set({
      sourceContractId: "space_source",
      memberUids: [ALICE_UID, BOB_UID],
      title: "مساحة أحمد و سارة",
      partyNames: ["أحمد", "سارة"],
      partyEmails: ["ahmed@example.com", "sara@example.com"],
      lastContractTitle: "عقد أول",
      documentCount: 0,
      paymentMemoCount: 0,
      createdAt: t1,
      updatedAt: t1,
    })
  );

  // Eve cannot read or list Alice & Bob's shared space
  await assertFails(eve.collection("spaces").doc(spaceId).get());
  await assertFails(
    eve.collection("spaces").where("memberUids", "array-contains", ALICE_UID).get()
  );

  // Shared Space Document upload & isolation
  await assertSucceeds(
    alice.collection("spaces").doc(spaceId).collection("documents").doc("doc_1").set({
      spaceId,
      uploadedByUid: ALICE_UID,
      uploadedByName: "أحمد",
      memberUids: [ALICE_UID, BOB_UID],
      title: "إيصال استلام مقدم",
      fileName: "receipt_01.jpg",
      mimeType: "image/jpeg",
      sizeBytes: 34000,
      sha256Hash: SAMPLE_HASH,
      extractedText: "Invoice Deposit 1500 EGP Signed Contract",
      createdAt: t1,
    })
  );
  await assertSucceeds(bob.collection("spaces").doc(spaceId).collection("documents").doc("doc_1").get());
  await assertFails(eve.collection("spaces").doc(spaceId).collection("documents").doc("doc_1").get());
  await assertFails(
    alice.collection("spaces").doc(spaceId).collection("documents").doc("doc_oversized_ocr").set({
      spaceId,
      uploadedByUid: ALICE_UID,
      uploadedByName: "أحمد",
      memberUids: [ALICE_UID, BOB_UID],
      title: "نص ضخم",
      fileName: "big.jpg",
      mimeType: "image/jpeg",
      sizeBytes: 12000,
      sha256Hash: SAMPLE_HASH,
      extractedText: "x".repeat(20050),
      createdAt: t1,
    })
  );

  // Shared Space Payment Memo create, mark PAID, and cross-user isolation
  await assertSucceeds(
    alice.collection("spaces").doc(spaceId).collection("paymentMemos").doc("memo_1").set({
      spaceId,
      createdByUid: ALICE_UID,
      createdByName: "أحمد",
      memberUids: [ALICE_UID, BOB_UID],
      title: "القسط الشهري الأول",
      amount: 1500,
      currency: "جنيه",
      payerUid: BOB_UID,
      payerName: "سارة",
      dueDate: "2026-12-15",
      status: "PENDING",
      note: "دفعة شهر ديسمبر",
      createdAt: t1,
      updatedAt: t1,
    })
  );
  await assertSucceeds(
    bob.collection("spaces").doc(spaceId).collection("paymentMemos").doc("memo_1").update({
      status: "PAID",
      paidAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(eve.collection("spaces").doc(spaceId).collection("paymentMemos").doc("memo_1").get());
  // Paid memo cannot be deleted
  await assertFails(alice.collection("spaces").doc(spaceId).collection("paymentMemos").doc("memo_1").delete());

  // Targeted email/phone invite notification query
  await assertSucceeds(
    alice.collection("contracts").doc("invited_c1").set({
      creatorId: ALICE_UID,
      creatorName: "أحمد",
      creatorEmail: "ahmed@example.com",
      memberUids: [ALICE_UID],
      inviteCode: SECURE_TEST_INVITE,
      invitedPartyName: "سارة",
      invitedPartyContact: "sara@example.com",
      contractType: "PROMISSORY_NOTE",
      title: "كمبيالة مدعوة بالبريد",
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
    alice.collection("invites").doc(SECURE_TEST_INVITE).set({
      contractId: "invited_c1",
      creatorId: ALICE_UID,
      creatorName: "أحمد",
      contractTitle: "كمبيالة مدعوة بالبريد",
      contractType: "PROMISSORY_NOTE",
      invitedName: "سارة",
      invitedContact: "sara@example.com",
      inviteChannel: "EMAIL",
      shareLink: `https://etafaqna.app/join?code=${SECURE_TEST_INVITE}`,
      status: "OPEN",
      createdAt: t1,
    })
  );
  // Bob (whose auth token email is sara@example.com) can query his pending invites
  await assertSucceeds(
    bob.collection("invites").where("invitedContact", "==", "sara@example.com").get()
  );
  // Eve cannot query Bob's invites
  await assertFails(
    eve.collection("invites").where("invitedContact", "==", "sara@example.com").get()
  );

  // Future contract created directly inside the verified shared space for both parties succeeds
  await assertSucceeds(
    alice.collection("contracts").doc("future_contract_1").set({
      creatorId: ALICE_UID,
      creatorName: "أحمد",
      creatorEmail: "ahmed@example.com",
      memberUids: [ALICE_UID, BOB_UID],
      spaceId,
      inviteCode: SECURE_TEST_INVITE,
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

  // Bilateral payment reminders: Alice sends a reminder, both Alice & Bob can read, Eve is denied
  await assertSucceeds(
    alice.collection("spaces").doc(spaceId).collection("paymentReminders").doc("auto_future_contract_1_2026-11-29").set({
      spaceId,
      contractId: "future_contract_1",
      contractTitle: "كمبيالة جديدة داخل المساحة",
      dueDate: "2026-11-30",
      amount: 3000,
      currency: "جنيه",
      memberUids: [ALICE_UID, BOB_UID],
      triggeredByUid: ALICE_UID,
      triggeredByName: "أحمد",
      reminderType: "AUTO_DUE",
      reminderKey: "auto_future_contract_1_2026-11-29",
      message: "تذكير دفع تلقائي: ميعاد الاستحقاق غدًا",
      createdAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(
    bob.collection("spaces").doc(spaceId).collection("paymentReminders").where("memberUids", "array-contains", BOB_UID).get()
  );
  await assertFails(
    eve.collection("spaces").doc(spaceId).collection("paymentReminders").doc("auto_future_contract_1_2026-11-29").get()
  );
  // Reminders are immutable append-only records
  await assertFails(
    alice.collection("spaces").doc(spaceId).collection("paymentReminders").doc("auto_future_contract_1_2026-11-29").delete()
  );

  // Immutable Shared Space Activity Logs: members can append & read, nobody can update/delete, Eve is denied
  const activityLogRef = alice.collection("spaces").doc(spaceId).collection("activityLogs").doc("act_1");
  await assertSucceeds(
    activityLogRef.set({
      spaceId,
      actorUid: ALICE_UID,
      actorName: "أحمد",
      memberUids: [ALICE_UID, BOB_UID],
      eventType: "DOCUMENT_UPLOADED",
      targetId: "doc_1",
      targetTitle: "إيصال استلام مقدم",
      summary: "رفع مستند: إيصال استلام مقدم",
      deviceInfo: "Pixel 9",
      createdAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(
    bob.collection("spaces").doc(spaceId).collection("activityLogs").where("memberUids", "array-contains", BOB_UID).get()
  );
  await assertFails(
    eve.collection("spaces").doc(spaceId).collection("activityLogs").doc("act_1").get()
  );
  await assertFails(
    alice.collection("spaces").doc(spaceId).collection("activityLogs").doc("act_1").update({ summary: "tampered" })
  );
  await assertFails(
    alice.collection("spaces").doc(spaceId).collection("activityLogs").doc("act_1").delete()
  );

  // Document Annotations (notes, highlights, stamps) on doc_1
  const noteRef = alice.collection("spaces").doc(spaceId).collection("documentAnnotations").doc("ann_note_1");
  await assertSucceeds(
    noteRef.set({
      spaceId,
      documentId: "doc_1",
      memberUids: [ALICE_UID, BOB_UID],
      authorUid: ALICE_UID,
      authorName: "أحمد",
      annotationType: "NOTE",
      colorHex: "#F59E0B",
      xNorm: 0.42,
      yNorm: 0.65,
      text: "تمت مطابقة رقم الإيصال مع العقد",
      createdAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(
    bob.collection("spaces").doc(spaceId).collection("documentAnnotations").doc("ann_stamp_1").set({
      spaceId,
      documentId: "doc_1",
      memberUids: [ALICE_UID, BOB_UID],
      authorUid: BOB_UID,
      authorName: "سارة",
      annotationType: "STAMP",
      colorHex: "#15803D",
      xNorm: 0.72,
      yNorm: 0.80,
      text: "معتمد ✓",
      createdAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(
    alice.collection("spaces").doc(spaceId).collection("documentAnnotations").where("memberUids", "array-contains", ALICE_UID).get()
  );
  // Annotation targeting a non-existent document is rejected
  await assertFails(
    alice.collection("spaces").doc(spaceId).collection("documentAnnotations").doc("ann_bad_doc").set({
      spaceId,
      documentId: "missing_doc",
      memberUids: [ALICE_UID, BOB_UID],
      authorUid: ALICE_UID,
      authorName: "أحمد",
      annotationType: "HIGHLIGHT",
      colorHex: "#FACC15",
      xNorm: 0.2,
      yNorm: 0.3,
      widthNorm: 0.4,
      heightNorm: 0.1,
      text: "بند مهم",
      createdAt: new Date(Date.now() - 1000),
    })
  );
  // Eve cannot read annotations; Bob cannot delete Alice's note, Alice can delete her own note
  await assertFails(
    eve.collection("spaces").doc(spaceId).collection("documentAnnotations").doc("ann_note_1").get()
  );
  await assertFails(
    bob.collection("spaces").doc(spaceId).collection("documentAnnotations").doc("ann_note_1").delete()
  );
  await assertSucceeds(
    alice.collection("spaces").doc(spaceId).collection("documentAnnotations").doc("ann_note_1").delete()
  );
});

test("WhatsApp verification fields are server-authoritative and cannot be modified by clients", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  // Client cannot create a user profile with whatsappVerified or phoneVerified set to true
  await assertFails(
    alice.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "أحمد علي",
      email: "ahmed@example.com",
      whatsappVerified: true,
      whatsappPhoneNumber: "+201012345678",
      verificationStatus: "unverified",
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "أحمد علي",
      email: "ahmed@example.com",
      phoneVerified: true,
      phoneNumber: "+201012345678",
      verificationStatus: "unverified",
      createdAt: past,
      updatedAt: past,
    })
  );

  // Normal profile creation succeeds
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

  // Client cannot directly update whatsappVerified or phoneVerified
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      whatsappVerified: true,
      whatsappPhoneNumber: "+201012345678",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      phoneVerified: true,
      phoneNumber: "+201012345678",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Server writes WhatsApp verification fields via privileged backend; client can read & still update displayName/ID status
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(ALICE_UID).update({
      whatsappVerified: true,
      whatsappPhoneNumber: "+201012345678",
      whatsappPhoneHash: SAMPLE_HASH,
      whatsappVerifiedAt: past,
      verificationMethod: "egy_cloud_whatsapp",
      updatedAt: past,
    });
    await ctx.firestore().collection("whatsappChallenges").doc("wac_alice_1").set({
      uid: ALICE_UID,
      tokenHash: SAMPLE_HASH,
      phoneHash: SAMPLE_HASH,
      e164Phone: "+201012345678",
      maskedPhone: "+2010****678",
      countryCode: "EG",
      status: "VERIFIED",
      createdAtMs: Date.now() - 10000,
      expiresAtMs: Date.now() + 290000,
    });
    await ctx.firestore().collection("phoneClaims").doc("claim_hash_1").set({
      uid: ALICE_UID,
      method: "egy_cloud_whatsapp",
    });
  });

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).update({
      displayName: "أحمد علي الموثق",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Challenge read is owner-only; client writes to challenges and server-only collections are denied
  await assertSucceeds(alice.collection("whatsappChallenges").doc("wac_alice_1").get());
  await assertFails(bob.collection("whatsappChallenges").doc("wac_alice_1").get());
  await assertFails(
    alice.collection("whatsappChallenges").doc("wac_forged").set({
      uid: ALICE_UID,
      status: "VERIFIED",
    })
  );
  await assertFails(alice.collection("phoneClaims").doc("claim_hash_1").get());
  await assertFails(alice.collection("whatsappWebhookEvents").doc("evt_1").get());
  await assertFails(alice.collection("whatsappVerificationAudit").doc("aud_1").get());
});

test("Signing does not require SMS/WhatsApp phone verification even on legacy contracts with requirePhoneVerification=true", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const t1 = new Date(Date.now() - 10000);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("spaces").doc(`${ALICE_UID}_${BOB_UID}`).set({
      memberUids: [ALICE_UID, BOB_UID],
      title: "مساحة ثنائية",
      partyNames: ["أحمد", "سارة"],
      partyEmails: ["a@e.com", "b@e.com"],
      createdAt: t1,
      updatedAt: t1,
    });
    await db.collection("contracts").doc("legacy_flagged_contract_1").set({
      creatorId: ALICE_UID,
      creatorName: "أحمد",
      creatorEmail: "ahmed@example.com",
      memberUids: [ALICE_UID, BOB_UID],
      spaceId: `${ALICE_UID}_${BOB_UID}`,
      inviteCode: "ETQLEG01",
      requirePhoneVerification: true,
      contractType: "PROMISSORY_NOTE",
      title: "عقد قديم بدون حظر هاتفي",
      terms: "بنود",
      currency: "جنيه",
      status: "PENDING_APPROVALS",
      snapshotHash: SAMPLE_HASH,
      attachmentCount: 0,
      signatureCount: 0,
      createdAt: t1,
      updatedAt: t1,
    });
    await db.collection("users").doc(BOB_UID).set({
      userId: BOB_UID,
      displayName: "سارة",
      email: "sara@example.com",
      whatsappVerified: false,
      verificationStatus: "unverified",
      createdAt: t1,
      updatedAt: t1,
    });
  });

  // Direct client write to signatures is forbidden; Worker writes authoritative signature regardless of requirePhoneVerification
  await assertFails(
    bob.collection("contracts").doc("legacy_flagged_contract_1").collection("signatures").doc(BOB_UID).set({
      userId: BOB_UID,
      memberUids: [ALICE_UID, BOB_UID],
      signerName: "سارة",
      signerEmail: "sara@example.com",
      role: "COUNTERPARTY",
      signatureSvgPath: "M 5 5 L 25 25",
      deviceModel: "Pixel 9",
      verificationStatus: "google_verified",
      contractHashAtSigning: SAMPLE_HASH,
      acceptedTerms: true,
      signedAt: new Date(Date.now() - 1000),
    })
  );
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("contracts").doc("legacy_flagged_contract_1").collection("signatures").doc(BOB_UID).set({
      userId: BOB_UID,
      memberUids: [ALICE_UID, BOB_UID],
      signerName: "سارة",
      signerEmail: "sara@example.com",
      role: "COUNTERPARTY",
      signatureSvgPath: "M 5 5 L 25 25",
      deviceModel: "Pixel 9",
      verificationStatus: "google_verified",
      contractHashAtSigning: SAMPLE_HASH,
      acceptedTerms: true,
      signedAt: new Date(Date.now() - 1000),
    });
  });
  await assertSucceeds(
    alice.collection("contracts").doc("legacy_flagged_contract_1").collection("signatures").doc(BOB_UID).get()
  );
});

test("Document categories and tags validate enums/limits and allow member categorization updates", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const eve = testEnv.authenticatedContext(EVE_UID).firestore();
  const t1 = new Date(Date.now() - 10000);
  const spaceId = `${ALICE_UID}_${BOB_UID}`;

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("spaces").doc(spaceId).set({
      memberUids: [ALICE_UID, BOB_UID],
      title: "مساحة التصنيفات",
      partyNames: ["أحمد", "سارة"],
      partyEmails: ["a@e.com", "b@e.com"],
      createdAt: t1,
      updatedAt: t1,
    });
  });

  // Invalid category rejected on contract create
  await assertFails(
    alice.collection("contracts").doc("cat_bad_contract").set({
      creatorId: ALICE_UID,
      creatorName: "أحمد",
      creatorEmail: "a@e.com",
      memberUids: [ALICE_UID, BOB_UID],
      spaceId,
      inviteCode: SECURE_TEST_INVITE,
      contractType: "RENTAL",
      title: "عقد إيجار شقة",
      terms: "بنود الإيجار",
      currency: "جنيه",
      status: "PENDING_APPROVALS",
      snapshotHash: SAMPLE_HASH,
      attachmentCount: 0,
      signatureCount: 0,
      category: "INVALID_CAT",
      tags: ["إيجار"],
      createdAt: t1,
      updatedAt: t1,
    })
  );

  // Too many tags (> 10) rejected on contract create
  await assertFails(
    alice.collection("contracts").doc("cat_many_tags").set({
      creatorId: ALICE_UID,
      creatorName: "أحمد",
      creatorEmail: "a@e.com",
      memberUids: [ALICE_UID, BOB_UID],
      spaceId,
      inviteCode: SECURE_TEST_INVITE,
      contractType: "RENTAL",
      title: "عقد إيجار شقة",
      terms: "بنود الإيجار",
      currency: "جنيه",
      status: "PENDING_APPROVALS",
      snapshotHash: SAMPLE_HASH,
      attachmentCount: 0,
      signatureCount: 0,
      category: "RENTAL",
      tags: ["t1", "t2", "t3", "t4", "t5", "t6", "t7", "t8", "t9", "t10", "t11"],
      createdAt: t1,
      updatedAt: t1,
    })
  );

  // Valid contract with category and tags succeeds
  await assertSucceeds(
    alice.collection("contracts").doc("cat_good_contract").set({
      creatorId: ALICE_UID,
      creatorName: "أحمد",
      creatorEmail: "a@e.com",
      memberUids: [ALICE_UID, BOB_UID],
      spaceId,
      inviteCode: SECURE_TEST_INVITE,
      contractType: "RENTAL",
      title: "عقد إيجار شقة المعادي",
      terms: "بنود الإيجار",
      currency: "جنيه",
      status: "PENDING_APPROVALS",
      snapshotHash: SAMPLE_HASH,
      attachmentCount: 0,
      signatureCount: 0,
      category: "RENTAL",
      tags: ["إيجار", "سكن"],
      createdAt: t1,
      updatedAt: t1,
    })
  );

  // Space document with category and tags succeeds, and member (Bob) can update category/tags only
  await assertSucceeds(
    alice.collection("spaces").doc(spaceId).collection("documents").doc("doc_cat_1").set({
      spaceId,
      uploadedByUid: ALICE_UID,
      uploadedByName: "أحمد",
      memberUids: [ALICE_UID, BOB_UID],
      title: "عقد العمل السنوي",
      fileName: "work_contract.pdf",
      mimeType: "application/pdf",
      sizeBytes: 18500,
      sha256Hash: SAMPLE_HASH,
      category: "EMPLOYMENT",
      tags: ["توظيف", "راتب"],
      createdAt: t1,
    })
  );

  await assertSucceeds(
    bob.collection("spaces").doc(spaceId).collection("documents").doc("doc_cat_1").update({
      category: "LEGAL",
      tags: ["توظيف", "موثق"],
    })
  );

  // Member cannot tamper with immutable sha256Hash when updating category/tags
  await assertFails(
    bob.collection("spaces").doc(spaceId).collection("documents").doc("doc_cat_1").update({
      category: "PERSONAL",
      sha256Hash: "0".repeat(64),
    })
  );

  // Non-member cannot update category/tags
  await assertFails(
    eve.collection("spaces").doc(spaceId).collection("documents").doc("doc_cat_1").update({
      category: "PERSONAL",
      tags: ["اختراق"],
    })
  );

  // Attachment with category and tags succeeds and can be re-tagged by member while unlocked
  await assertSucceeds(
    alice.collection("contracts").doc("cat_good_contract").collection("attachments").doc("att_cat_1").set({
      uploadedByUid: ALICE_UID,
      uploadedByName: "أحمد",
      memberUids: [ALICE_UID, BOB_UID],
      fileName: "lease_scan.jpg",
      mimeType: "image/jpeg",
      sizeBytes: 12400,
      sha256Hash: SAMPLE_HASH,
      category: "RENTAL",
      tags: ["إيجار"],
      createdAt: t1,
    })
  );

  await assertSucceeds(
    bob.collection("contracts").doc("cat_good_contract").collection("attachments").doc("att_cat_1").update({
      category: "FINANCIAL",
      tags: ["إيجار", "إيصال سداد"],
    })
  );
});

test("Egy Cloud Secure ID: credentials, sessions, audit, recovery state (no plaintext secrets), QR single-use, and non-PII authenticity", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const eve = testEnv.authenticatedContext(EVE_UID).firestore();
  const unauth = testEnv.unauthenticatedContext().firestore();
  const now = Date.now();
  const t1 = new Date(now - 5000);

  // Owner Passkey credential + Session + Audit + RecoveryState
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("securityCredentials").doc("cred_1").set({
      uid: ALICE_UID,
      label: "Pixel 9 Keystore",
      mode: "LOCAL_KEYSTORE_FALLBACK",
      rpId: "device-keystore.local",
      publicKeyFingerprint: "abcdef1234567890",
      deviceName: "Google Pixel 9",
      active: true,
      createdAtMs: now - 2000,
      lastUsedAtMs: now - 1000,
    })
  );
  await assertFails(
    bob.collection("users").doc(ALICE_UID).collection("securityCredentials").doc("cred_1").get()
  );

  // Client cannot write FIDO2_RP_CONFIGURED passkey records directly (Worker-only)
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("securityCredentials").doc("forged_fido2").set({
      uid: ALICE_UID,
      label: "Forged Passkey",
      mode: "FIDO2_RP_CONFIGURED",
      rpId: "auth.etafaqna.app",
      publicKeyFingerprint: "abcdef1234567890",
      deviceName: "Google Pixel 9",
      active: true,
      createdAtMs: now - 2000,
    })
  );

  // Recovery state is Worker-only (clients cannot write ANY recoveryState fields, including offline fallback)
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("recoveryState").doc("config").set({
      uid: ALICE_UID,
      totpEnabled: true,
      totpSecret: "JBSWY3DPEHPK3PXP",
    })
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("recoveryState").doc("config").set({
      uid: ALICE_UID,
      totpEnabled: true,
      totpServerBacked: true,
    })
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("recoveryState").doc("config").set({
      uid: ALICE_UID,
      totpEnabled: false,
      totpServerBacked: false,
      recoveryServerBacked: false,
      recoveryCodeHashes: [{ codeId: "rc_1", salt: "aa11", hashHex: SAMPLE_HASH, used: false }],
      lastGeneratedAtMs: now,
    })
  );

  // User security audit separation: legacy securityAudit & server trustedSecurityAudit are read-only;
  // client device events live exclusively in clientSecurityEvents.
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(ALICE_UID).collection("recoveryState").doc("config").set({
      uid: ALICE_UID,
      totpEnabled: true,
      totpServerBacked: true,
    });
    await db.collection("users").doc(ALICE_UID).collection("securityAudit").doc("legacy_ev_1").set({
      uid: ALICE_UID,
      eventType: "LEGACY_SIGN_IN",
      category: "SESSION",
      titleAr: "سجل أمان قديم",
      detailAr: "",
      severity: "INFO",
      createdAtMs: now - 10000,
    });
    await db.collection("users").doc(ALICE_UID).collection("trustedSecurityAudit").doc("srv_ev_1").set({
      uid: ALICE_UID,
      eventType: "RECOVERY_FACTOR_RESET_EXECUTED",
      category: "RECOVERY",
      titleAr: "سجل خادم موثق",
      detailAr: "Worker",
      severity: "CRITICAL",
      trustSource: "SERVER_TRUSTED",
      createdAtMs: now - 5000,
    });
  });
  await assertSucceeds(alice.collection("users").doc(ALICE_UID).collection("recoveryState").doc("config").get());
  await assertSucceeds(alice.collection("users").doc(ALICE_UID).collection("securityAudit").doc("legacy_ev_1").get());
  await assertSucceeds(alice.collection("users").doc(ALICE_UID).collection("trustedSecurityAudit").doc("srv_ev_1").get());
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("securityAudit").doc("forged_legacy").set({
      uid: ALICE_UID,
      eventType: "FORGED",
      category: "AUTH",
      titleAr: "مرفوض",
      detailAr: "",
      severity: "INFO",
      createdAtMs: now,
    })
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("trustedSecurityAudit").doc("forged_trusted").set({
      uid: ALICE_UID,
      eventType: "FORGED",
      category: "AUTH",
      titleAr: "مرفوض",
      detailAr: "",
      severity: "CRITICAL",
      trustSource: "SERVER_TRUSTED",
      createdAtMs: now,
    })
  );
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("clientSecurityEvents").doc("cli_ev_1").set({
      uid: ALICE_UID,
      eventType: "BIOMETRIC_UNLOCK",
      category: "AUTH",
      titleAr: "فتح حيوي محلي",
      detailAr: "Pixel 9",
      severity: "INFO",
      trustSource: "CLIENT_REPORTED",
      createdAtMs: now,
    })
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("clientSecurityEvents").doc("cli_ev_1").update({
      titleAr: "تم التلاعب بالحدث",
    })
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("clientSecurityEvents").doc("cli_ev_1").delete()
  );

  // Dynamic QR challenges, approvals, and authenticity registry writes are ALL Worker-only in Phase 4
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("contracts").doc("space_source_qr").set({
      memberUids: [ALICE_UID, BOB_UID]
    });
  });
  await assertSucceeds(
    alice.collection("spaces").doc(`${ALICE_UID}_${BOB_UID}`).set({
      sourceContractId: "space_source_qr",
      memberUids: [ALICE_UID, BOB_UID],
      title: "مساحة المصادقة",
      partyNames: ["أحمد", "سارة"],
      partyEmails: ["ahmed@example.com", "sara@example.com"],
      createdAt: t1,
      updatedAt: t1,
    })
  );
  await assertSucceeds(
    alice.collection("contracts").doc("c_qr_1").set({
      creatorId: ALICE_UID,
      creatorName: "أحمد",
      creatorEmail: "ahmed@example.com",
      memberUids: [ALICE_UID, BOB_UID],
      spaceId: `${ALICE_UID}_${BOB_UID}`,
      inviteCode: SECURE_TEST_INVITE,
      contractType: "GENERAL",
      title: "اتفاقية تحدي QR",
      terms: "بنود",
      currency: "جنيه",
      status: "PENDING_APPROVALS",
      snapshotHash: SAMPLE_HASH,
      version: 1,
      attachmentCount: 0,
      signatureCount: 0,
      createdAt: t1,
      updatedAt: t1,
    })
  );

  const challengeHash = SAMPLE_HASH;
  await assertFails(
    alice.collection("qrChallenges").doc(challengeHash).set({
      purpose: "AGREEMENT_INVITATION",
      issuerUid: ALICE_UID,
      issuerDisplayName: "أحمد",
      targetContractId: "c_qr_1",
      targetInviteCode: SECURE_TEST_INVITE,
      status: "ACTIVE",
      createdAtMs: now,
      expiresAtMs: now + 120000,
    })
  );
  await assertFails(bob.collection("qrChallenges").get());
  await assertFails(bob.collection("qrChallenges").doc(challengeHash).get());

  await assertFails(
    bob.collection("contracts").doc("c_qr_1").collection("approvals").doc("app_1").set({
      contractId: "c_qr_1",
      uid: BOB_UID,
      approverName: "سارة",
      snapshotHash: SAMPLE_HASH,
      version: 1,
      attachmentHashes: [],
      authMethod: "PASSKEY",
      status: "ACTIVE",
      approvedAtMs: now,
    })
  );

  // Direct client reads and writes to the sensitive registry are blocked.
  // The Worker exposes a sanitized verification response instead.
  await assertFails(
    alice.collection("agreementAuthenticity").doc("EC-1234-ABCD-5678").set({
      contractId: "c_qr_1",
      agreementTitle: "كمبيالة موثقة",
      contractType: "PROMISSORY_NOTE",
      snapshotHash: SAMPLE_HASH,
      version: 1,
      status: "PENDING_APPROVALS",
      signatureCount: 0,
      approvalCount: 1,
      revoked: false,
      updatedAtMs: now,
    })
  );
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("agreementAuthenticity").doc("EC-1234-ABCD-5678").set({
      contractId: "c_qr_1",
      agreementTitle: "كمبيالة موثقة",
      contractType: "PROMISSORY_NOTE",
      snapshotHash: SAMPLE_HASH,
      version: 1,
      status: "PENDING_APPROVALS",
      signatureCount: 0,
      approvalCount: 1,
      revoked: false,
      updatedAtMs: now,
    });
  });
  await assertFails(unauth.collection("agreementAuthenticity").doc("EC-1234-ABCD-5678").get());
  await assertFails(alice.collection("agreementAuthenticity").doc("EC-1234-ABCD-5678").get());
  await assertFails(unauth.collection("agreementAuthenticity").get());
});

test("Red-Team Security Hardening: blocks client status forgery, fabricated approvals/signatures/hashes, authenticity tampering, and Worker collections", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const eve = testEnv.authenticatedContext(EVE_UID).firestore();
  const unauth = testEnv.unauthenticatedContext().firestore();
  const now = Date.now();
  const t1 = new Date(now - 10_000);
  const spaceId = `${ALICE_UID}_${BOB_UID}`;

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("spaces").doc(spaceId).set({
      memberUids: [ALICE_UID, BOB_UID],
      title: "مساحة الاختبار الأمني",
      partyNames: ["أحمد", "سارة"],
      partyEmails: ["a@e.com", "b@e.com"],
      createdAt: t1,
      updatedAt: t1,
    });
    await db.collection("contracts").doc("red_team_c1").set({
      creatorId: ALICE_UID,
      creatorName: "أحمد",
      creatorEmail: "a@e.com",
      memberUids: [ALICE_UID, BOB_UID],
      spaceId,
      inviteCode: "ETQRED01",
      contractType: "PROMISSORY_NOTE",
      title: "عقد اختبار الاختراق",
      terms: "بنود أصلية",
      currency: "جنيه",
      status: "PENDING_APPROVALS",
      snapshotHash: SAMPLE_HASH,
      version: 1,
      attachmentCount: 0,
      signatureCount: 0,
      createdAt: t1,
      updatedAt: t1,
    });
    await db.collection("qrChallenges").doc("1".repeat(64)).set({
      purpose: "CROSS_DEVICE_SESSION_AUTH",
      issuerUid: ALICE_UID,
      issuerDisplayName: "أحمد",
      status: "ACTIVE",
      createdAtMs: now - 5000,
      expiresAtMs: now + 60000,
    });
  });

  // 1. Unauthenticated read/write denied on private collections
  await assertFails(unauth.collection("contracts").doc("red_team_c1").get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).get());

  // 2. Client cannot self-upgrade verificationStatus or fabricate verificationIdHash/verifiedAt
  await assertFails(
    alice.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "أحمد",
      email: "a@e.com",
      verificationStatus: "manually_reviewed",
      createdAt: t1,
      updatedAt: t1,
    })
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "أحمد",
      email: "a@e.com",
      verificationStatus: "verified_id_selfie",
      verifiedAt: t1,
      createdAt: t1,
      updatedAt: t1,
    })
  );

  // 3. Direct client writes to signatures & approvals fail even for contract members!
  await assertFails(
    alice.collection("contracts").doc("red_team_c1").collection("approvals").doc(`${ALICE_UID}_v1`).set({
      contractId: "red_team_c1",
      uid: ALICE_UID,
      approverName: "أحمد",
      snapshotHash: SAMPLE_HASH,
      version: 1,
      attachmentHashes: [],
      authMethod: "WEBAUTHN_PASSKEY",
      status: "ACTIVE",
      approvedAtMs: now,
    })
  );
  await assertFails(
    bob.collection("contracts").doc("red_team_c1").collection("signatures").doc(BOB_UID).set({
      userId: BOB_UID,
      memberUids: [ALICE_UID, BOB_UID],
      signerName: "سارة",
      signerEmail: "b@e.com",
      role: "COUNTERPARTY",
      signatureSvgPath: "M 1 1 L 2 2",
      deviceModel: "Pixel",
      verificationStatus: "verified_id_selfie",
      contractHashAtSigning: SAMPLE_HASH,
      acceptedTerms: true,
      signedAt: t1,
    })
  );
  await assertFails(eve.collection("contracts").doc("red_team_c1").get());

  // 4. Client cannot read/consume QR challenges directly in Firestore (Worker-only)
  await assertFails(bob.collection("qrChallenges").doc("1".repeat(64)).get());
  await assertFails(
    bob.collection("qrChallenges").doc("1".repeat(64)).update({
      status: "CONSUMED",
      consumedAtMs: now,
      consumedByUid: BOB_UID,
    })
  );

  // 5. Client cannot tamper with contract signatureCount, SIGNED, or COMPLETED directly
  await assertFails(
    alice.collection("contracts").doc("red_team_c1").update({
      signatureCount: 1,
      status: "PENDING_APPROVALS",
      updatedAt: new Date(now),
    })
  );
  await assertFails(
    bob.collection("contracts").doc("red_team_c1").update({
      signatureCount: 2,
      status: "SIGNED",
      updatedAt: new Date(now),
    })
  );
  await assertFails(
    alice.collection("contracts").doc("red_team_c1").update({
      status: "COMPLETED",
      updatedAt: new Date(now),
    })
  );

  // 6. Client cannot directly write or modify agreementAuthenticity records (Worker-only)
  await assertFails(
    alice.collection("agreementAuthenticity").doc("EC-RED-9999-0001").set({
      contractId: "red_team_c1",
      agreementTitle: "عقد اختبار الاختراق",
      contractType: "PROMISSORY_NOTE",
      snapshotHash: SAMPLE_HASH,
      exportedPdfSha256: SAMPLE_HASH,
      version: 1,
      status: "SIGNED",
      signatureCount: 2,
      approvalCount: 2,
      revoked: false,
      updatedAtMs: now,
    })
  );

  // 7. Server-only Worker collections must be strictly inaccessible from any client
  const serverCollections = [
    "secureIdServerTotp",
    "secureIdServerRecovery",
    "secureIdWebAuthnChallenges",
    "secureIdWebAuthnCredentials",
    "secureIdRateLimits",
    "secureIdStrongAuthGrants",
  ];
  for (const col of serverCollections) {
    await assertFails(alice.collection(col).doc("doc_1").get());
    await assertFails(alice.collection(col).doc("doc_1").set({ uid: ALICE_UID }));
  }
});

test("Final Handover Rules: securitySessions locks uid/createdAtMs on update and v1->v2 bump allows signatureCount reset only with version+hash increment", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = Date.now();
  const t1 = new Date(now - 10_000);
  const spaceId = `${ALICE_UID}_${BOB_UID}`;

  // 1. securitySessions create & owner heartbeat/revoke vs immutable field tampering
  const sessionRef = alice.collection("users").doc(ALICE_UID).collection("securitySessions").doc("sess_pixel9");
  await assertSucceeds(
    sessionRef.set({
      sessionId: "sess_pixel9",
      uid: ALICE_UID,
      deviceLabel: "Google Pixel 9",
      platform: "Android 15",
      authMethod: "WEBAUTHN_PASSKEY",
      active: true,
      createdAtMs: now - 5000,
      lastActiveAtMs: now - 5000,
    })
  );
  await assertSucceeds(
    sessionRef.update({
      lastActiveAtMs: now,
      active: false,
      revokedAtMs: now,
    })
  );
  // Changing uid or createdAtMs on update must fail
  await assertFails(sessionRef.update({ uid: BOB_UID }));
  await assertFails(sessionRef.update({ createdAtMs: now }));
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("securitySessions").doc("sess_pixel9").get());

  // 2. Contract v1->v2 attachment bump permits signatureCount reset to 0 only when version == ext.version + 1 and snapshotHash changes
  const v2Hash = "f".repeat(64);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("spaces").doc(spaceId).set({
      memberUids: [ALICE_UID, BOB_UID],
      title: "مساحة الاختبار",
      partyNames: ["أحمد", "سارة"],
      partyEmails: ["a@e.com", "b@e.com"],
      createdAt: t1,
      updatedAt: t1,
    });
    await db.collection("contracts").doc("c_v1_v2").set({
      creatorId: ALICE_UID,
      creatorName: "أحمد",
      creatorEmail: "a@e.com",
      memberUids: [ALICE_UID, BOB_UID],
      spaceId,
      inviteCode: "ETQV1201",
      contractType: "RENTAL",
      title: "عقد إصدار أول",
      terms: "بنود أصلية",
      currency: "جنيه",
      status: "PENDING_APPROVALS",
      snapshotHash: SAMPLE_HASH,
      version: 1,
      attachmentCount: 0,
      attachmentHashes: [],
      signatureCount: 1,
      createdAt: t1,
      updatedAt: t1,
    });
  });

  // Resetting signatureCount without incrementing version & changing snapshotHash MUST fail
  await assertFails(
    alice.collection("contracts").doc("c_v1_v2").update({
      attachmentCount: 1,
      attachmentHashes: [v2Hash],
      signatureCount: 0,
      updatedAt: new Date(now),
    })
  );

  // Arbitrarily inflating signatureCount during v1->v2 attachment update MUST fail
  await assertFails(
    alice.collection("contracts").doc("c_v1_v2").update({
      attachmentCount: 1,
      attachmentHashes: [v2Hash],
      snapshotHash: v2Hash,
      version: 2,
      signatureCount: 2,
      updatedAt: new Date(now),
    })
  );

  // Temporary fail-closed safeguard: partial signatures block attachment
  // mutations, even if a client attempts to reset the count and bump version.
  await assertFails(
    alice.collection("contracts").doc("c_v1_v2").update({
      attachmentCount: 1,
      attachmentHashes: [v2Hash],
      snapshotHash: v2Hash,
      version: 2,
      signatureCount: 0,
      updatedAt: new Date(now),
    })
  );
  // A new unsigned revision remains able to add an attachment.
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("contracts").doc("c_v1_v2").update({ signatureCount: 0 });
  });
  await assertSucceeds(
    alice.collection("contracts").doc("c_v1_v2").update({
      attachmentCount: 1,
      attachmentHashes: [v2Hash],
      snapshotHash: v2Hash,
      version: 2,
      signatureCount: 0,
      updatedAt: new Date(now),
    })
  );

  // Action 6 (category/tags update) MUST succeed without hitting expression limit
  await assertSucceeds(
    bob.collection("contracts").doc("c_v1_v2").update({
      category: "RENTAL",
      tags: ["إيجار", "v2"],
      updatedAt: new Date(now),
    })
  );
});

test("Final Delivery Rules: Pre-completion partial-sig revision preserves v1 signature, SIGNED/COMPLETED lock edits, securitySessions block resurrection, and recoveryHoldUntilMs is Worker-only", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = Date.now();
  const t1 = new Date(now - 20_000);
  const spaceId = `${ALICE_UID}_${BOB_UID}`;
  const v2Hash = "e".repeat(64);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "أحمد",
      email: "a@e.com",
      verificationStatus: "google_verified",
      createdAt: t1,
      updatedAt: t1,
    });
    await db.collection("spaces").doc(spaceId).set({
      memberUids: [ALICE_UID, BOB_UID],
      title: "مساحة العقود",
      partyNames: ["أحمد", "سارة"],
      partyEmails: ["a@e.com", "b@e.com"],
      createdAt: t1,
      updatedAt: t1,
    });

    // Partially signed PENDING_APPROVALS contract (Alice signed v1; Bob hasn't signed yet)
    await db.collection("contracts").doc("c_partial_rev").set({
      creatorId: ALICE_UID,
      creatorName: "أحمد",
      creatorEmail: "a@e.com",
      memberUids: [ALICE_UID, BOB_UID],
      spaceId,
      inviteCode: "ETQPART1",
      contractType: "RENTAL",
      title: "عقد قبل الإتمام",
      terms: "بنود v1",
      amount: 5000,
      currency: "جنيه",
      status: "PENDING_APPROVALS",
      snapshotHash: SAMPLE_HASH,
      version: 1,
      attachmentCount: 0,
      attachmentHashes: [],
      signatureCount: 1,
      createdAt: t1,
      updatedAt: t1,
    });
    await db.collection("contracts").doc("c_partial_rev").collection("signatures").doc(ALICE_UID).set({
      userId: ALICE_UID,
      memberUids: [ALICE_UID, BOB_UID],
      signerName: "أحمد",
      signerEmail: "a@e.com",
      role: "CREATOR",
      signatureSvgPath: "M 1 1 L 10 10",
      deviceModel: "Pixel",
      verificationStatus: "google_verified",
      contractHashAtSigning: SAMPLE_HASH,
      contractVersion: 1,
      acceptedTerms: true,
      signedAt: t1,
    });

    // Fully SIGNED contract + COMPLETED contract
    await db.collection("contracts").doc("c_locked_signed").set({
      creatorId: ALICE_UID,
      creatorName: "أحمد",
      creatorEmail: "a@e.com",
      memberUids: [ALICE_UID, BOB_UID],
      spaceId,
      inviteCode: "ETQSIG01",
      contractType: "SALE",
      title: "عقد موقع بالكامل",
      terms: "بنود نهائية",
      amount: 12000,
      currency: "جنيه",
      status: "SIGNED",
      snapshotHash: SAMPLE_HASH,
      version: 1,
      attachmentCount: 0,
      attachmentHashes: [],
      signatureCount: 2,
      createdAt: t1,
      updatedAt: t1,
    });
    await db.collection("contracts").doc("c_locked_done").set({
      creatorId: ALICE_UID,
      creatorName: "أحمد",
      creatorEmail: "a@e.com",
      memberUids: [ALICE_UID, BOB_UID],
      spaceId,
      inviteCode: "ETQDON01",
      contractType: "SALE",
      title: "عقد مكتمل",
      terms: "بنود مكتملة",
      amount: 12000,
      currency: "جنيه",
      status: "COMPLETED",
      snapshotHash: SAMPLE_HASH,
      version: 1,
      attachmentCount: 0,
      attachmentHashes: [],
      signatureCount: 2,
      createdAt: t1,
      updatedAt: t1,
    });
  });

  // 1a. Pre-completion modification WITHOUT bumping version or resetting signatureCount fails
  await assertFails(
    alice.collection("contracts").doc("c_partial_rev").update({
      terms: "بنود معدلة خلسة",
      updatedAt: new Date(now),
    })
  );

  // 1b. Creator pre-completion revision advancing version to 2, new snapshotHash, and signatureCount = 0 succeeds
  await assertSucceeds(
    alice.collection("contracts").doc("c_partial_rev").update({
      terms: "بنود v2 المعدلة قبل الإتمام",
      amount: 5500,
      snapshotHash: v2Hash,
      version: 2,
      signatureCount: 0,
      updatedAt: new Date(now),
    })
  );
  // Historical v1 signature doc MUST remain readable & preserved intact
  const v1SigSnap = await bob.collection("contracts").doc("c_partial_rev").collection("signatures").doc(ALICE_UID).get();
  if (!v1SigSnap.exists || v1SigSnap.data().contractHashAtSigning !== SAMPLE_HASH) {
    throw new Error("Expected historical v1 signature to remain intact after pre-completion v2 revision");
  }

  // 2. Unauthorized modification attempts on SIGNED or COMPLETED contracts MUST fail even with version bump
  await assertFails(
    alice.collection("contracts").doc("c_locked_signed").update({
      terms: "محاولة تعديل عقد موقع",
      snapshotHash: v2Hash,
      version: 2,
      signatureCount: 0,
      status: "PENDING_APPROVALS",
      updatedAt: new Date(now),
    })
  );
  await assertFails(
    alice.collection("contracts").doc("c_locked_done").update({
      terms: "محاولة تعديل عقد مكتمل",
      snapshotHash: v2Hash,
      version: 2,
      signatureCount: 0,
      status: "PENDING_APPROVALS",
      updatedAt: new Date(now),
    })
  );

  // 3. securitySessions blocks active: false -> true resurrection & authMethod tampering
  const sessRef = alice.collection("users").doc(ALICE_UID).collection("securitySessions").doc("sess_anti_res");
  await assertSucceeds(
    sessRef.set({
      sessionId: "sess_anti_res",
      uid: ALICE_UID,
      deviceLabel: "Pixel 9",
      platform: "Android 15",
      authMethod: "WEBAUTHN_PASSKEY",
      active: true,
      createdAtMs: now - 10_000,
      lastActiveAtMs: now - 5_000,
    })
  );
  await assertFails(sessRef.update({ authMethod: "GOOGLE_FIREBASE", lastActiveAtMs: now }));
  await assertSucceeds(sessRef.update({ active: false, revokedAtMs: now - 1000, lastActiveAtMs: now - 1000 }));
  await assertFails(sessRef.update({ active: true, lastActiveAtMs: now }));

  // 4. Client CANNOT set or tamper with recoveryHoldUntilMs / lastRecoveryResetAtMs on users/{uid}
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      recoveryHoldUntilMs: 0,
      updatedAt: new Date(now),
    })
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      lastRecoveryResetAtMs: now,
      updatedAt: new Date(now),
    })
  );
});

