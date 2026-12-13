const { initializeTestEnvironment, assertFails, assertSucceeds } = require('@firebase/rules-unit-testing');
const { test, before, after, beforeEach } = require('node:test');
const fs = require('node:fs');

const projectId = process.env.GCP_PROJECT || 'demo-no-project';
const [host, port] = (process.env.FIRESTORE_EMULATOR_HOST || '127.0.0.1:8085').split(':');
const aliceUid = 'alice_uid_123';
const bobUid = 'bob_uid_456';
const eveUid = 'eve_uid_789';
const hash = 'a'.repeat(64);
const secureCode = 'ABCDEFGHJKLMNPQRSTUVWXYZ';
let env;

before(async () => {
  env = await initializeTestEnvironment({
    projectId,
    firestore: { rules: fs.readFileSync('./firestore.rules', 'utf8'), host, port: Number(port) },
  });
});
after(async () => { if (env) await env.cleanup(); });
beforeEach(async () => { await env.clearFirestore(); });

function contractData(members = [aliceUid]) {
  const past = new Date(Date.now() - 30000);
  return {
    creatorId: aliceUid, creatorName: 'Alice', creatorEmail: 'alice@example.com',
    memberUids: members, inviteCode: secureCode, contractType: 'GENERAL',
    title: 'Private contract', terms: 'Private terms', currency: 'EGP',
    status: 'PENDING_APPROVALS', snapshotHash: hash, version: 1,
    attachmentCount: 0, signatureCount: 0, createdAt: past, updatedAt: past,
  };
}
function attachmentData(members) {
  return {
    uploadedByUid: aliceUid, uploadedByName: 'Alice', memberUids: members,
    fileName: 'private.pdf', mimeType: 'application/pdf', sizeBytes: 100,
    sha256Hash: hash, extractedText: 'private material', createdAt: new Date(Date.now() - 10000),
  };
}
function eventData(members) {
  return {
    actorUid: aliceUid, actorName: 'Alice', memberUids: members, action: 'CREATED',
    summary: 'private activity', snapshotHash: hash, deviceInfo: 'test',
    trustSource: 'CLIENT_REPORTED', createdAt: new Date(Date.now() - 10000),
  };
}

test('valid contract edits with maximal tags and attachment hashes stay within rules limits', async () => {
  const alice = env.authenticatedContext(aliceUid).firestore();
  const past = new Date(Date.now() - 30000);
  const full = { ...contractData(), invitedPartyName: 'Bob', invitedPartyContact: 'bob@example.com',
    requirePhoneVerification: false, requireFreshApproval: true, amount: 5,
    dueDate: '2026-12-31', attachmentHashes: Array(49).fill('a'.repeat(64)),
    authenticityRefCode: 'EC-TEST12345', attachmentCount: 49, category: 'GENERAL',
    tags: Array(10).fill('tag'), createdAt: past, updatedAt: past };
  await assertSucceeds(alice.collection('contracts').doc('full_create').set({ ...full, attachmentCount: 0, attachmentHashes: [] }));
  for (const id of ['terms', 'contact', 'attachments', 'tags']) {
    await env.withSecurityRulesDisabled(ctx => ctx.firestore().collection('contracts').doc(id).set(full));
  }
  const update = id => alice.collection('contracts').doc(id);
  await assertSucceeds(update('terms').update({ title: 'Revised', snapshotHash: 'b'.repeat(64), version: 2, signatureCount: 0, updatedAt: new Date() }));
  await assertSucceeds(update('contact').update({ invitedPartyContact: 'other@example.com', updatedAt: new Date() }));
  await assertSucceeds(update('attachments').update({ attachmentCount: 50, attachmentHashes: Array(50).fill('a'.repeat(64)), snapshotHash: 'b'.repeat(64), version: 2, signatureCount: 0, updatedAt: new Date() }));
  await assertSucceeds(update('tags').update({ category: 'LEGAL', tags: Array(10).fill('updated'), updatedAt: new Date() }));
});

test('partial signatures block attachment creates, deletes, and parent attachment changes', async () => {
  const alice = env.authenticatedContext(aliceUid).firestore();
  const memberUids = [aliceUid];
  await env.withSecurityRulesDisabled(async ctx => {
    const ref = ctx.firestore().collection('contracts').doc('partial_signature');
    await ref.set({ ...contractData(memberUids), attachmentCount: 1,
      attachmentHashes: ['a'.repeat(64)], signatureCount: 1 });
    await ref.collection('attachments').doc('existing').set(attachmentData(memberUids));
    await ctx.firestore().collection('contracts').doc('unsigned').set({ ...contractData(memberUids),
      attachmentCount: 1, attachmentHashes: ['a'.repeat(64)], signatureCount: 0 });
  });
  const partial = alice.collection('contracts').doc('partial_signature');
  await assertFails(partial.collection('attachments').doc('new').set(attachmentData(memberUids)));
  await assertFails(partial.collection('attachments').doc('existing').delete());
  await assertFails(partial.update({ attachmentCount: 2, attachmentHashes: ['a'.repeat(64), 'b'.repeat(64)],
    snapshotHash: 'b'.repeat(64), version: 2, signatureCount: 0, updatedAt: new Date() }));
  const unsigned = alice.collection('contracts').doc('unsigned');
  await assertSucceeds(unsigned.collection('attachments').doc('new').set(attachmentData(memberUids)));
  await assertFails(unsigned.update({ attachmentCount: 2, attachmentHashes: ['a'.repeat(64), 'b'.repeat(64)], updatedAt: new Date() }));
  await assertSucceeds(unsigned.update({ attachmentCount: 2, attachmentHashes: ['a'.repeat(64), 'b'.repeat(64)],
    snapshotHash: 'b'.repeat(64), version: 2, signatureCount: 0, updatedAt: new Date() }));
});

test('narrow invitation and attachment edits reject unauthorized and invalid changes', async () => {
  const alice = env.authenticatedContext(aliceUid).firestore();
  const eve = env.authenticatedContext(eveUid).firestore();
  await env.withSecurityRulesDisabled(async ctx => {
    await ctx.firestore().collection('contracts').doc('narrow_edits').set(contractData());
    await ctx.firestore().collection('contracts').doc('bilateral_edits').set(contractData([aliceUid, bobUid]));
  });
  const ref = alice.collection('contracts').doc('narrow_edits');
  const updatedAt = new Date();
  await assertFails(eve.collection('contracts').doc('narrow_edits').update({ invitedPartyContact: 'eve@example.com', updatedAt }));
  await assertFails(ref.update({ invitedPartyContact: 'x'.repeat(121), updatedAt }));
  await assertFails(ref.update({ invitedPartyName: 123, updatedAt }));
  await assertFails(alice.collection('contracts').doc('bilateral_edits').update({ invitedPartyContact: 'x@example.com', updatedAt }));
  await assertFails(ref.update({ attachmentCount: 51, attachmentHashes: [], snapshotHash: 'b'.repeat(64), version: 2, signatureCount: 0, updatedAt }));
  await assertFails(ref.update({ attachmentCount: 1, attachmentHashes: 'invalid', snapshotHash: 'b'.repeat(64), version: 2, signatureCount: 0, updatedAt }));
  await assertFails(ref.update({ attachmentCount: 1, attachmentHashes: [], snapshotHash: 'short', version: 2, signatureCount: 0, updatedAt }));
  await assertFails(ref.update({ attachmentCount: 1, attachmentHashes: [], snapshotHash: 'b'.repeat(64), version: 2, signatureCount: 1, updatedAt }));
});

test('a bilateral space requires an existing contract with precisely both members', async () => {
  const alice = env.authenticatedContext(aliceUid).firestore();
  const bob = env.authenticatedContext(bobUid).firestore();
  const eve = env.authenticatedContext(eveUid).firestore();
  const spaceId = [aliceUid, bobUid].sort().join('_');
  const space = {
    sourceContractId: 'private_contract', memberUids: [aliceUid, bobUid],
    title: 'Private space', partyNames: ['Alice', 'Bob'],
    partyEmails: ['alice@example.com', 'bob@example.com'],
    createdAt: new Date(Date.now() - 30000), updatedAt: new Date(Date.now() - 30000),
  };
  // Reading a missing space is required for the app's create-if-missing flow.
  const absent = await assertSucceeds(alice.collection('spaces').doc(spaceId).get());
  if (absent.exists) throw new Error('test expected an absent space');
  await assertFails(alice.collection('spaces').doc(spaceId).set(space));
  await env.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection('contracts').doc('private_contract').set(contractData([aliceUid]));
  });
  await assertFails(alice.collection('spaces').doc(spaceId).set(space));
  await env.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection('contracts').doc('private_contract').update({ memberUids: [aliceUid, bobUid] });
  });
  const wrongPair = { ...space, memberUids: [aliceUid, eveUid] };
  await assertFails(eve.collection('spaces').doc([aliceUid, eveUid].sort().join('_')).set(wrongPair));
  await assertFails(eve.collection('spaces').doc(spaceId).set(space));
  await assertSucceeds(bob.collection('spaces').doc(spaceId).set(space));
  await assertSucceeds(alice.collection('spaces').doc(spaceId).get());
  await assertFails(eve.collection('spaces').doc(spaceId).get());
  await assertFails(alice.collection('spaces').doc(spaceId).update({ sourceContractId: 'other' }));
});

test('space members cannot create forged signature activity, while legacy records remain readable', async () => {
  const spaceId = [aliceUid, bobUid].sort().join('_');
  const past = new Date(Date.now() - 30000);
  const members = [aliceUid, bobUid];
  const event = {
    spaceId, actorUid: aliceUid, actorName: 'Alice', memberUids: members,
    eventType: 'SIGNATURE_ADDED', summary: 'A signature was allegedly added',
    deviceInfo: 'test device', createdAt: past,
  };
  await env.withSecurityRulesDisabled(async (ctx) => {
    const ref = ctx.firestore().collection('spaces').doc(spaceId);
    await ref.set({ memberUids: members, title: 'Private space', partyNames: ['Alice', 'Bob'],
      partyEmails: ['alice@example.com', 'bob@example.com'], createdAt: past, updatedAt: past });
    await ref.collection('activityLogs').doc('legacy_signature').set(event);
  });
  const alice = env.authenticatedContext(aliceUid).firestore();
  const bob = env.authenticatedContext(bobUid).firestore();
  const eve = env.authenticatedContext(eveUid).firestore();
  const logs = alice.collection('spaces').doc(spaceId).collection('activityLogs');
  await assertFails(logs.doc('forged_signature').set(event));
  await assertSucceeds(logs.doc('normal_activity').set({ ...event, eventType: 'CONTRACT_CREATED' }));
  await assertSucceeds(bob.collection('spaces').doc(spaceId).collection('activityLogs').doc('legacy_signature').get());
  await assertFails(eve.collection('spaces').doc(spaceId).collection('activityLogs').doc('legacy_signature').get());
  await assertFails(logs.doc('legacy_signature').update({ summary: 'altered' }));
  await assertFails(logs.doc('legacy_signature').delete());
});

test('only the server can add a contract member even when an attacker knows the contract id', async () => {
  await env.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection('contracts').doc('private_contract').set(contractData());
  });
  const eve = env.authenticatedContext(eveUid).firestore();
  await assertFails(eve.collection('contracts').doc('private_contract').update({
    memberUids: [aliceUid, eveUid], status: 'PENDING_APPROVALS', updatedAt: new Date(),
  }));
  await assertFails(eve.collection('contracts').doc('private_contract').get());
  await env.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection('contracts').doc('private_contract').update({
      memberUids: [aliceUid, bobUid], status: 'PENDING_APPROVALS', updatedAt: new Date(),
    });
  });
  await assertSucceeds(env.authenticatedContext(bobUid).firestore().collection('contracts').doc('private_contract').get());
});

test('an outsider cannot create an invite for another user’s contract', async () => {
  await env.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection('contracts').doc('private_contract').set(contractData());
  });
  const eve = env.authenticatedContext(eveUid).firestore();
  await assertFails(eve.collection('invites').doc(secureCode).set({
    contractId: 'private_contract', creatorId: eveUid, creatorName: 'Eve',
    contractTitle: 'Misleading invitation', contractType: 'GENERAL', status: 'OPEN',
    createdAt: new Date(Date.now() - 10000),
  }));
});

test('new contracts require a 24-character high-alphabet invite code, while legacy contracts remain editable', async () => {
  const alice = env.authenticatedContext(aliceUid).firestore();
  await assertFails(alice.collection('contracts').doc('weak_code').set({ ...contractData(), inviteCode: 'ETQ12345' }));
  await assertFails(alice.collection('contracts').doc('bad_alphabet').set({ ...contractData(), inviteCode: 'A'.repeat(23) + '0' }));
  await assertSucceeds(alice.collection('contracts').doc('strong_code').set(contractData()));
  await env.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection('contracts').doc('legacy_code').set({ ...contractData(), inviteCode: 'ETQ12345' });
  });
  await assertSucceeds(alice.collection('contracts').doc('legacy_code').update({
    category: 'GENERAL', updatedAt: new Date(),
  }));
});

test('only creator can directly fetch an invite; targeted notifications require verified email', async () => {
  await env.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection('contracts').doc('private_contract').set(contractData());
    await ctx.firestore().collection('invites').doc(secureCode).set({
      contractId: 'private_contract', creatorId: aliceUid, creatorName: 'Alice',
      contractTitle: 'Private contract', contractType: 'GENERAL', invitedContact: 'bob@example.com',
      status: 'OPEN', createdAt: new Date(Date.now() - 10000),
    });
  });
  const bobVerified = env.authenticatedContext(bobUid, {email: 'bob@example.com', email_verified: true}).firestore();
  const bobUnverified = env.authenticatedContext(bobUid, {email: 'bob@example.com', email_verified: false}).firestore();
  await assertFails(bobVerified.collection('invites').doc(secureCode).get());
  await assertFails(bobUnverified.collection('invites').where('invitedContact', '==', 'bob@example.com').get());
  await assertSucceeds(bobVerified.collection('invites').where('invitedContact', '==', 'bob@example.com').get());
  await assertSucceeds(env.authenticatedContext(aliceUid).firestore().collection('invites').doc(secureCode).get());
});

test('a recovery hold cannot be bypassed by deleting and recreating the user profile', async () => {
  const holdUntil = Date.now() + 24 * 60 * 60 * 1000;
  const past = new Date(Date.now() - 10000);
  await env.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection('users').doc(aliceUid).set({
      userId: aliceUid, displayName: 'Alice', email: 'alice@example.com',
      verificationStatus: 'unverified', createdAt: past, updatedAt: past,
      recoveryHoldUntilMs: holdUntil, lastRecoveryResetAtMs: Date.now() - 10000,
    });
  });
  const ref = env.authenticatedContext(aliceUid).firestore().collection('users').doc(aliceUid);
  await assertFails(ref.delete());
  await assertFails(ref.set({
    userId: aliceUid, displayName: 'Alice', email: 'alice@example.com',
    verificationStatus: 'unverified', createdAt: past, updatedAt: past,
  }));
  const stored = await assertSucceeds(ref.get());
  if (stored.data().recoveryHoldUntilMs !== holdUntil) throw new Error('Recovery hold changed');
});

test('contract attachments cannot grant outsiders access by forging or expanding memberUids', async () => {
  await env.withSecurityRulesDisabled(async (ctx) => {
    const ref = ctx.firestore().collection('contracts').doc('private_contract');
    await ref.set(contractData([aliceUid, bobUid]));
    await ref.collection('attachments').doc('legitimate').set(attachmentData([aliceUid, bobUid]));
    await ref.collection('attachments').doc('legacy_forged').set(attachmentData([aliceUid, bobUid, eveUid]));
  });
  const alice = env.authenticatedContext(aliceUid).firestore();
  const eve = env.authenticatedContext(eveUid).firestore();
  const attachments = alice.collection('contracts').doc('private_contract').collection('attachments');
  await assertFails(attachments.doc('forged').set(attachmentData([aliceUid, bobUid, eveUid])));
  await assertFails(attachments.doc('legitimate').update({ memberUids: [aliceUid, bobUid, eveUid] }));
  await assertSucceeds(attachments.doc('allowed').set(attachmentData([aliceUid, bobUid])));
  await assertFails(eve.collection('contracts').doc('private_contract').collection('attachments').doc('legacy_forged').get());
  await assertSucceeds(env.authenticatedContext(bobUid).firestore().collection('contracts').doc('private_contract').collection('attachments').doc('legitimate').get());
});

test('client activity cannot expose records to forged members, including existing forged records', async () => {
  await env.withSecurityRulesDisabled(async (ctx) => {
    const ref = ctx.firestore().collection('contracts').doc('private_contract');
    await ref.set(contractData([aliceUid, bobUid]));
    await ref.collection('clientActivityLogs').doc('legacy_forged').set(eventData([aliceUid, bobUid, eveUid]));
  });
  const alice = env.authenticatedContext(aliceUid).firestore();
  const eve = env.authenticatedContext(eveUid).firestore();
  const logs = alice.collection('contracts').doc('private_contract').collection('clientActivityLogs');
  await assertFails(logs.doc('forged').set(eventData([aliceUid, bobUid, eveUid])));
  await assertSucceeds(logs.doc('allowed').set(eventData([aliceUid, bobUid])));
  await assertFails(eve.collection('contracts').doc('private_contract').collection('clientActivityLogs').doc('legacy_forged').get());
  await assertSucceeds(env.authenticatedContext(bobUid).firestore().collection('contracts').doc('private_contract').collection('clientActivityLogs').doc('allowed').get());
});
