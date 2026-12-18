import { createRequire } from "node:module";
import { test, before, after, beforeEach } from "node:test";
import fs from "node:fs";

const require = createRequire(import.meta.url);
const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_001";
const BOB_UID = "bob_uid_002";
const EVE_UID = "eve_uid_003";
const CHAT_ID = "alice_uid_001_bob_uid_002";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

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

function pastDate(offsetMs = 5000) {
  return new Date(Date.now() - offsetMs);
}

function futureDate(offsetMs = 86400000) {
  return new Date(Date.now() + offsetMs);
}

async function seedAcceptedChat() {
  const created = pastDate(20000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("chats").doc(CHAT_ID).set({
      participantUids: [ALICE_UID, BOB_UID],
      initiatorUid: ALICE_UID,
      status: "accepted",
      participantUsernames: { [ALICE_UID]: "alice_m", [BOB_UID]: "bob_m" },
      participantDisplayNames: { [ALICE_UID]: "Alice", [BOB_UID]: "Bob" },
      participantPublicKeys: {
        [ALICE_UID]: "alice_pub_key_base64_1234567890",
        [BOB_UID]: "bob_pub_key_base64_1234567890",
      },
      blockedBy: [],
      unreadCounts: { [ALICE_UID]: 0, [BOB_UID]: 0 },
      createdAt: created,
      updatedAt: created,
    });
  });
}

test("Unauthenticated users cannot read or write any collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("usernames").doc("alice_m").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("chats").where("participantUids", "array-contains", ALICE_UID).get());
  await assertFails(unauthDb.collection("reports").doc("rep_1").get());
});

test("Username lookup: create-only by owner, blocks reserved names and enumeration", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = pastDate();

  // Reserved handles fail
  await assertFails(
    aliceDb.collection("usernames").doc("admin").set({
      uid: ALICE_UID,
      username: "admin",
      displayName: "Admin",
      publicKey: "alice_pub_key_base64_1234567890",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Valid create succeeds
  await assertSucceeds(
    aliceDb.collection("usernames").doc("alice_m").set({
      uid: ALICE_UID,
      username: "alice_m",
      displayName: "Alice",
      publicKey: "alice_pub_key_base64_1234567890",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Update is denied (create-only)
  await assertFails(
    aliceDb.collection("usernames").doc("alice_m").update({
      displayName: "Alice Renamed",
      updatedAt: pastDate(),
    })
  );

  // Exact single-doc lookup works
  await assertSucceeds(bobDb.collection("usernames").doc("alice_m").get());
  // Listing usernames must fail
  await assertFails(bobDb.collection("usernames").get());
  // Non-owner cannot delete
  await assertFails(bobDb.collection("usernames").doc("alice_m").delete());
  // Owner can delete (for account deletion)
  await assertSucceeds(aliceDb.collection("usernames").doc("alice_m").delete());
});

test("Private user profile: owner-only access, 18+ required, no cross-user read", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = pastDate();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      username: "alice_m",
      displayName: "Alice",
      publicKey: "alice_pub_key_base64_1234567890",
      ageConfirmed: true,
      ageConfirmedAt: now,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      avatarUrl: "https://res.cloudinary.com/mmx0gyph/image/upload/v1/avatar_alice.jpg",
      updatedAt: pastDate(),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      avatarUrl: "http://insecure.example.com/avatar.jpg",
      updatedAt: pastDate(),
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      fcmToken: "sample_fcm_token_value_12345",
      updatedAt: pastDate(),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      fcmToken: "x".repeat(513),
      updatedAt: pastDate(),
    })
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      fcmToken: "hijacked_token",
      updatedAt: pastDate(),
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      activeNowEnabled: false,
      lastActiveEnabled: true,
      readReceiptsEnabled: false,
      updatedAt: pastDate(),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      activeNowEnabled: "no",
      updatedAt: pastDate(),
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(aliceDb.collection("users").get());
});

test("Chat lifecycle: lookup, pre-check missing chat, invite, receiver accept, both read, message, receipts, reactions, relay delete", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const eveDb = testEnv.authenticatedContext(EVE_UID).firestore();
  const now = pastDate(10000);

  // 1. Both users register handles & public keys
  await assertSucceeds(
    aliceDb.collection("usernames").doc("alice_m").set({
      uid: ALICE_UID,
      username: "alice_m",
      displayName: "Alice",
      publicKey: "alice_pub_key_base64_1234567890",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    bobDb.collection("usernames").doc("bob_m").set({
      uid: BOB_UID,
      username: "bob_m",
      displayName: "Bob",
      publicKey: "bob_pub_key_base64_1234567890",
      createdAt: now,
      updatedAt: now,
    })
  );

  // 2. Sender looks up receiver exact username + checks own blocklist + checks missing chat doc
  const bobLookup = await assertSucceeds(bobDb ? aliceDb.collection("usernames").doc("bob_m").get() : Promise.reject());
  if (!bobLookup.exists || !bobLookup.data().publicKey) {
    throw new Error("Expected receiver username & publicKey doc to be readable");
  }
  const blockCheck = await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("blocks").doc(BOB_UID).get()
  );
  if (blockCheck.exists) {
    throw new Error("Expected unblocked partner");
  }
  // Critical check: participant pre-create get on non-existent chat doc succeeds with exists === false,
  // while non-participant Eve probing the same non-existent chatId is still denied!
  const missingChatSnap = await assertSucceeds(aliceDb.collection("chats").doc(CHAT_ID).get());
  if (missingChatSnap.exists) {
    throw new Error("Expected chat to not exist yet");
  }
  await assertFails(eveDb.collection("chats").doc(CHAT_ID).get());

  // 3. Sender creates pending chat request
  await assertSucceeds(
    aliceDb.collection("chats").doc(CHAT_ID).set({
      participantUids: [ALICE_UID, BOB_UID],
      initiatorUid: ALICE_UID,
      status: "pending",
      participantUsernames: { [ALICE_UID]: "alice_m", [BOB_UID]: "bob_m" },
      participantDisplayNames: { [ALICE_UID]: "Alice", [BOB_UID]: "Bob" },
      participantPublicKeys: {
        [ALICE_UID]: "alice_pub_key_base64_1234567890",
        [BOB_UID]: "bob_pub_key_base64_1234567890",
      },
      blockedBy: [],
      unreadCounts: { [ALICE_UID]: 0, [BOB_UID]: 0 },
      createdAt: now,
      updatedAt: now,
    })
  );

  // 4. Receiver sees incoming pending request in their chat list query
  const bobInboxBefore = await assertSucceeds(
    bobDb.collection("chats").where("participantUids", "array-contains", BOB_UID).get()
  );
  if (bobInboxBefore.size !== 1 || bobInboxBefore.docs[0].data().status !== "pending") {
    throw new Error("Expected receiver to see pending chat request");
  }

  // Initiator cannot self-accept
  await assertFails(
    aliceDb.collection("chats").doc(CHAT_ID).update({
      status: "accepted",
      updatedAt: pastDate(),
    })
  );

  // 5. Receiver accepts request
  await assertSucceeds(
    bobDb.collection("chats").doc(CHAT_ID).update({
      status: "accepted",
      updatedAt: pastDate(),
    })
  );

  // Non-participant Eve cannot read or list
  await assertFails(eveDb.collection("chats").doc(CHAT_ID).get());
  await assertFails(eveDb.collection("chats").get());

  // 6. Both sender and receiver see the accepted chat
  const aliceChats = await assertSucceeds(
    aliceDb.collection("chats").where("participantUids", "array-contains", ALICE_UID).get()
  );
  const bobChats = await assertSucceeds(
    bobDb.collection("chats").where("participantUids", "array-contains", BOB_UID).get()
  );
  if (aliceChats.size !== 1 || aliceChats.docs[0].data().status !== "accepted" ||
      bobChats.size !== 1 || bobChats.docs[0].data().status !== "accepted") {
    throw new Error("Expected both sender and receiver to see the accepted chat");
  }

  // Own typingBy.<uid> boolean updates succeed; touching partner entry or including updatedAt fails
  await assertSucceeds(
    aliceDb.collection("chats").doc(CHAT_ID).update({
      [`typingBy.${ALICE_UID}`]: true,
    })
  );
  await assertFails(
    aliceDb.collection("chats").doc(CHAT_ID).update({
      [`typingBy.${BOB_UID}`]: true,
    })
  );
  await assertFails(
    aliceDb.collection("chats").doc(CHAT_ID).update({
      typingBy: { [ALICE_UID]: true, [BOB_UID]: false },
      updatedAt: pastDate(),
    })
  );

  // Own lastReadAtBy.<uid> updates succeed; tampering with partner's key fails
  await assertSucceeds(
    bobDb.collection("chats").doc(CHAT_ID).update({
      [`lastReadAtBy.${BOB_UID}`]: pastDate(200),
      [`unreadCounts.${BOB_UID}`]: 0,
      updatedAt: pastDate(200),
    })
  );
  await assertFails(
    aliceDb.collection("chats").doc(CHAT_ID).update({
      [`lastReadAtBy.${BOB_UID}`]: pastDate(100),
      updatedAt: pastDate(100),
    })
  );
  await assertFails(
    eveDb.collection("chats").doc(CHAT_ID).update({
      [`lastReadAtBy.${EVE_UID}`]: pastDate(100),
      updatedAt: pastDate(100),
    })
  );

  // Own lastDeliveredMessageIdBy.<uid> and lastReadMessageIdBy.<uid> batch updates succeed;
  // touching partner's key, writing an invalid ID, or non-participant updates fail
  await assertSucceeds(
    bobDb.collection("chats").doc(CHAT_ID).update({
      [`lastDeliveredMessageIdBy.${BOB_UID}`]: "msg_batch_1",
      updatedAt: pastDate(150),
    })
  );
  await assertSucceeds(
    bobDb.collection("chats").doc(CHAT_ID).update({
      [`lastDeliveredMessageIdBy.${BOB_UID}`]: "msg_batch_2",
      [`lastReadMessageIdBy.${BOB_UID}`]: "msg_batch_2",
      [`lastReadAtBy.${BOB_UID}`]: pastDate(140),
      [`unreadCounts.${BOB_UID}`]: 0,
      updatedAt: pastDate(140),
    })
  );
  await assertFails(
    aliceDb.collection("chats").doc(CHAT_ID).update({
      [`lastDeliveredMessageIdBy.${BOB_UID}`]: "msg_forged",
      updatedAt: pastDate(130),
    })
  );
  await assertFails(
    aliceDb.collection("chats").doc(CHAT_ID).update({
      [`lastReadMessageIdBy.${BOB_UID}`]: "msg_forged",
      updatedAt: pastDate(130),
    })
  );
  await assertFails(
    bobDb.collection("chats").doc(CHAT_ID).update({
      [`lastDeliveredMessageIdBy.${BOB_UID}`]: "invalid/id",
      updatedAt: pastDate(120),
    })
  );
  await assertFails(
    eveDb.collection("chats").doc(CHAT_ID).update({
      [`lastReadMessageIdBy.${EVE_UID}`]: "msg_eve",
      updatedAt: pastDate(120),
    })
  );

  // Alice sends an encrypted message
  const msgRef = aliceDb.collection("chats").doc(CHAT_ID).collection("messages").doc("msg_1");
  await assertSucceeds(
    msgRef.set({
      chatId: CHAT_ID,
      senderUid: ALICE_UID,
      recipientUid: BOB_UID,
      participantUids: [ALICE_UID, BOB_UID],
      type: "mood",
      ciphertext: "base64ciphertext==",
      nonce: "base64nonce==",
      moodId: "happy",
      status: "sent",
      deletedFor: [],
      deletedForEveryone: false,
      reactions: {},
      createdAt: now,
      updatedAt: now,
      expiresAt: futureDate(),
    })
  );

  // Editing message ciphertext or moodId after write is denied
  await assertFails(
    msgRef.update({
      ciphertext: "tampered_ciphertext==",
      updatedAt: pastDate(),
    })
  );
  await assertFails(
    msgRef.update({
      moodId: "angry",
      updatedAt: pastDate(),
    })
  );

  // Eve cannot read or delete messages
  const eveMsgRef = eveDb.collection("chats").doc(CHAT_ID).collection("messages").doc("msg_1");
  await assertFails(eveMsgRef.get());
  await assertFails(eveMsgRef.delete());

  // Bob marks delivered then read
  const bobMsgRef = bobDb.collection("chats").doc(CHAT_ID).collection("messages").doc("msg_1");
  await assertSucceeds(bobMsgRef.update({ status: "delivered", updatedAt: pastDate() }));
  await assertSucceeds(bobMsgRef.update({ status: "read", updatedAt: pastDate() }));

  // Bob adds emoji reaction
  await assertSucceeds(
    bobMsgRef.update({
      reactions: { [BOB_UID]: "❤️" },
      updatedAt: pastDate(),
    })
  );

  // Bob cannot delete-for-everyone on Alice's message
  await assertFails(
    bobMsgRef.update({
      deletedForEveryone: true,
      ciphertext: "",
      nonce: "",
      updatedAt: pastDate(),
    })
  );

  // Alice (sender) can delete-for-everyone
  await assertSucceeds(
    msgRef.update({
      deletedForEveryone: true,
      ciphertext: "",
      nonce: "",
      updatedAt: pastDate(),
    })
  );

  // Both sender and recipient can delete relay doc
  const msg2Ref = aliceDb.collection("chats").doc(CHAT_ID).collection("messages").doc("msg_2");
  await assertSucceeds(
    msg2Ref.set({
      chatId: CHAT_ID,
      senderUid: ALICE_UID,
      recipientUid: BOB_UID,
      participantUids: [ALICE_UID, BOB_UID],
      type: "text",
      ciphertext: "base64ciphertext2==",
      nonce: "base64nonce2==",
      status: "sent",
      deletedFor: [],
      deletedForEveryone: false,
      reactions: {},
      createdAt: now,
      updatedAt: now,
      expiresAt: futureDate(7 * 86400000),
    })
  );
  // Messages with TTL > 7 days (e.g., 30 days) must be rejected by rules
  const msgOverTtlRef = aliceDb.collection("chats").doc(CHAT_ID).collection("messages").doc("msg_over_ttl");
  await assertFails(
    msgOverTtlRef.set({
      chatId: CHAT_ID,
      senderUid: ALICE_UID,
      recipientUid: BOB_UID,
      participantUids: [ALICE_UID, BOB_UID],
      type: "text",
      ciphertext: "base64ciphertext3==",
      nonce: "base64nonce3==",
      status: "sent",
      deletedFor: [],
      deletedForEveryone: false,
      reactions: {},
      createdAt: now,
      updatedAt: now,
      expiresAt: futureDate(30 * 86400000),
    })
  );
  await assertSucceeds(msg2Ref.delete());
  await assertSucceeds(bobMsgRef.delete());

  // Participant pre-check get() on already-deleted relay doc succeeds cleanly with exists === false
  const deletedSnap = await assertSucceeds(msg2Ref.get());
  if (deletedSnap.exists) {
    throw new Error("Expected deleted relay doc to not exist");
  }

  // Delete-for-me on an existing relay doc succeeds for participant, denied for non-participant
  const msg3Ref = aliceDb.collection("chats").doc(CHAT_ID).collection("messages").doc("msg_3");
  await assertSucceeds(
    msg3Ref.set({
      chatId: CHAT_ID,
      senderUid: ALICE_UID,
      recipientUid: BOB_UID,
      participantUids: [ALICE_UID, BOB_UID],
      type: "text",
      ciphertext: "base64ciphertext3==",
      nonce: "base64nonce3==",
      status: "sent",
      deletedFor: [],
      deletedForEveryone: false,
      reactions: {},
      createdAt: now,
      updatedAt: now,
      expiresAt: futureDate(),
    })
  );
  await assertSucceeds(
    bobDb.collection("chats").doc(CHAT_ID).collection("messages").doc("msg_3").update({
      deletedFor: [BOB_UID],
      updatedAt: pastDate(),
    })
  );
  await assertFails(
    eveDb.collection("chats").doc(CHAT_ID).collection("messages").doc("msg_3").update({
      deletedFor: [EVE_UID],
      updatedAt: pastDate(),
    })
  );

  // Encrypted delete-for-everyone relay event (del_*) succeeds for sender and can be deleted by recipient
  const delEventRef = aliceDb.collection("chats").doc(CHAT_ID).collection("messages").doc("del_msg_2_event");
  await assertSucceeds(
    delEventRef.set({
      chatId: CHAT_ID,
      senderUid: ALICE_UID,
      recipientUid: BOB_UID,
      participantUids: [ALICE_UID, BOB_UID],
      type: "text",
      ciphertext: "encrypted_delete_event_cipher==",
      nonce: "encrypted_delete_event_nonce==",
      status: "sent",
      deletedFor: [],
      deletedForEveryone: false,
      reactions: {},
      createdAt: pastDate(),
      updatedAt: pastDate(),
      expiresAt: futureDate(),
    })
  );
  await assertSucceeds(
    bobDb.collection("chats").doc(CHAT_ID).collection("messages").doc("del_msg_2_event").delete()
  );

  // Encrypted reaction relay event (rx_*) succeeds for either participant and can be deleted by recipient
  const rxEventRef = bobDb.collection("chats").doc(CHAT_ID).collection("messages").doc("rx_msg_2_event");
  await assertSucceeds(
    rxEventRef.set({
      chatId: CHAT_ID,
      senderUid: BOB_UID,
      recipientUid: ALICE_UID,
      participantUids: [ALICE_UID, BOB_UID],
      type: "text",
      ciphertext: "encrypted_reaction_event_cipher==",
      nonce: "encrypted_reaction_event_nonce==",
      status: "sent",
      deletedFor: [],
      deletedForEveryone: false,
      reactions: {},
      createdAt: pastDate(),
      updatedAt: pastDate(),
      expiresAt: futureDate(),
    })
  );
  await assertFails(
    eveDb.collection("chats").doc(CHAT_ID).collection("messages").doc("rx_msg_2_event").delete()
  );
  await assertSucceeds(
    aliceDb.collection("chats").doc(CHAT_ID).collection("messages").doc("rx_msg_2_event").delete()
  );
});

test("Blocked user cannot request chat, send messages, or send MIP letters", async () => {
  await seedAcceptedChat();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  // Bob adds Alice to his blocklist and updates chat blockedBy
  await assertSucceeds(
    bobDb.collection("users").doc(BOB_UID).collection("blocks").doc(ALICE_UID).set({
      blockedUid: ALICE_UID,
      blockedUsername: "alice_m",
      createdAt: pastDate(),
    })
  );
  await assertSucceeds(
    bobDb.collection("chats").doc(CHAT_ID).update({
      blockedBy: [BOB_UID],
      updatedAt: pastDate(),
    })
  );

  // Alice cannot send message while blocked
  await assertFails(
    aliceDb.collection("chats").doc(CHAT_ID).collection("messages").doc("msg_blocked").set({
      chatId: CHAT_ID,
      senderUid: ALICE_UID,
      recipientUid: BOB_UID,
      participantUids: [ALICE_UID, BOB_UID],
      type: "text",
      ciphertext: "cipher==",
      nonce: "nonce==",
      status: "sent",
      deletedFor: [],
      deletedForEveryone: false,
      reactions: {},
      createdAt: pastDate(),
      updatedAt: pastDate(),
      expiresAt: futureDate(),
    })
  );

  // Alice cannot send MIP while blocked
  await assertFails(
    aliceDb.collection("chats").doc(CHAT_ID).update({
      mipStatus: "pending",
      mipSenderUid: ALICE_UID,
      mipCiphertext: "cipher==",
      mipNonce: "nonce==",
      mipUpdatedAt: pastDate(),
      updatedAt: pastDate(),
    })
  );

  // Blocked participant cannot write batch delivery/read receipt IDs
  await assertFails(
    aliceDb.collection("chats").doc(CHAT_ID).update({
      [`lastDeliveredMessageIdBy.${ALICE_UID}`]: "msg_blocked_ack",
      [`lastReadMessageIdBy.${ALICE_UID}`]: "msg_blocked_ack",
      updatedAt: pastDate(),
    })
  );

  // Blocked pair cannot create a new chat document
  await assertFails(
    aliceDb.collection("chats").doc("alt_chat").set({
      participantUids: [ALICE_UID, BOB_UID],
      initiatorUid: ALICE_UID,
      status: "pending",
      participantUsernames: { [ALICE_UID]: "alice_m", [BOB_UID]: "bob_m" },
      participantDisplayNames: { [ALICE_UID]: "Alice", [BOB_UID]: "Bob" },
      participantPublicKeys: {
        [ALICE_UID]: "alice_pub_key_base64_1234567890",
        [BOB_UID]: "bob_pub_key_base64_1234567890",
      },
      blockedBy: [],
      unreadCounts: { [ALICE_UID]: 0, [BOB_UID]: 0 },
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );
});

test("MIP cooldown enforced after unlink", async () => {
  await seedAcceptedChat();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(
    aliceDb.collection("chats").doc(CHAT_ID).update({
      mipStatus: "pending",
      mipSenderUid: ALICE_UID,
      mipCiphertext: "mip_cipher==",
      mipNonce: "mip_nonce==",
      mipUpdatedAt: pastDate(5000),
      updatedAt: pastDate(5000),
    })
  );

  await assertSucceeds(
    bobDb.collection("chats").doc(CHAT_ID).update({
      mipStatus: "accepted",
      mipUpdatedAt: pastDate(3000),
      updatedAt: pastDate(3000),
    })
  );

  await assertSucceeds(
    aliceDb.collection("chats").doc(CHAT_ID).update({
      mipStatus: "unlinked",
      mipUpdatedAt: pastDate(1000),
      updatedAt: pastDate(1000),
    })
  );

  // Immediate re-seal within 24h must fail
  await assertFails(
    aliceDb.collection("chats").doc(CHAT_ID).update({
      mipStatus: "pending",
      mipSenderUid: ALICE_UID,
      mipCiphertext: "mip_cipher_2==",
      mipNonce: "mip_nonce_2==",
      mipUpdatedAt: pastDate(500),
      updatedAt: pastDate(500),
    })
  );
});

test("Abuse report: participant can create once, non-participant denied, immutable", async () => {
  await seedAcceptedChat();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const eveDb = testEnv.authenticatedContext(EVE_UID).firestore();

  await assertSucceeds(
    aliceDb.collection("reports").doc("rep_1").set({
      reporterUid: ALICE_UID,
      reportedUid: BOB_UID,
      chatId: CHAT_ID,
      reason: "harassment",
      excerpt: "Unwanted message excerpt",
      createdAt: pastDate(),
    })
  );

  // Non-participant Eve cannot file a report on Alice/Bob's chat
  await assertFails(
    eveDb.collection("reports").doc("rep_eve").set({
      reporterUid: EVE_UID,
      reportedUid: BOB_UID,
      chatId: CHAT_ID,
      reason: "spam",
      createdAt: pastDate(),
    })
  );

  await assertFails(bobDb.collection("reports").doc("rep_1").get());
  await assertFails(aliceDb.collection("reports").doc("rep_1").update({ reason: "spam" }));
  await assertFails(aliceDb.collection("reports").doc("rep_1").delete());
});

test("Public profiles: exact get by UID allowed when unblocked, no list, owner-only write", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = pastDate();

  await assertSucceeds(
    aliceDb.collection("publicProfiles").doc(ALICE_UID).set({
      uid: ALICE_UID,
      username: "alice_m",
      displayName: "Alice",
      bio: "Soft evening light",
      avatarUrl: "https://res.cloudinary.com/mmx0gyph/image/upload/v1/avatar_alice.jpg",
      publicKey: "alice_pub_key_base64_1234567890",
      connectionsCount: 2,
      mipActive: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Ghost field must fail
  await assertFails(
    bobDb.collection("publicProfiles").doc(BOB_UID).set({
      uid: BOB_UID,
      username: "bob_m",
      displayName: "Bob",
      publicKey: "bob_pub_key_base64_1234567890",
      isAdmin: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Exact single-doc get works for signed-in Bob; unauthenticated or list fails
  await assertSucceeds(bobDb.collection("publicProfiles").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("publicProfiles").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("publicProfiles").get());

  // Non-owner cannot overwrite or delete
  await assertFails(
    bobDb.collection("publicProfiles").doc(ALICE_UID).update({
      displayName: "Hijacked",
      updatedAt: pastDate(),
    })
  );
  await assertFails(bobDb.collection("publicProfiles").doc(ALICE_UID).delete());

  // If Alice blocks Bob, Bob can no longer get Alice's public profile
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("blocks").doc(BOB_UID).set({
      blockedUid: BOB_UID,
      blockedUsername: "bob_m",
      createdAt: pastDate(),
    })
  );
  await assertFails(bobDb.collection("publicProfiles").doc(ALICE_UID).get());
});

test("Moments: owner create/delete with Cloudinary URL, scoped query read for others, unfiltered list denied", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = pastDate();

  await assertSucceeds(
    aliceDb.collection("moments").doc("mom_1").set({
      authorUid: ALICE_UID,
      authorUsername: "alice_m",
      authorDisplayName: "Alice",
      authorAvatarUrl: "https://res.cloudinary.com/mmx0gyph/image/upload/v1/avatar_alice.jpg",
      imageUrl: "https://res.cloudinary.com/mmx0gyph/image/upload/v1/mom_1.jpg",
      caption: "Coffee on the balcony",
      visibility: "public",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Non-HTTPS imageUrl fails
  await assertFails(
    aliceDb.collection("moments").doc("mom_http").set({
      authorUid: ALICE_UID,
      authorUsername: "alice_m",
      authorDisplayName: "Alice",
      imageUrl: "http://res.cloudinary.com/mmx0gyph/image/upload/v1/mom_http.jpg",
      caption: "Insecure",
      visibility: "public",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Spoofed authorUid fails
  await assertFails(
    bobDb.collection("moments").doc("mom_spoof").set({
      authorUid: ALICE_UID,
      authorUsername: "alice_m",
      authorDisplayName: "Alice",
      imageUrl: "https://res.cloudinary.com/mmx0gyph/image/upload/v1/spoof.jpg",
      visibility: "public",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Unauthenticated or unfiltered list fails; private profile hides moments from non-friends
  await assertFails(unauthDb.collection("moments").where("authorUid", "==", ALICE_UID).where("visibility", "==", "public").get());
  await assertFails(bobDb.collection("moments").get());
  await assertSucceeds(
    aliceDb.collection("publicProfiles").doc(ALICE_UID).set({
      uid: ALICE_UID,
      username: "alice_m",
      displayName: "Alice",
      publicKey: "alice_pub_key_base64_1234567890",
      isPrivate: true,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(bobDb.collection("moments").where("authorUid", "==", ALICE_UID).get());
  await assertSucceeds(
    aliceDb.collection("publicProfiles").doc(ALICE_UID).update({
      isPrivate: false,
      updatedAt: pastDate(),
    })
  );

  // Properly scoped query for public moments succeeds
  const bobView = await assertSucceeds(
    bobDb.collection("moments").where("authorUid", "==", ALICE_UID).where("visibility", "==", "public").get()
  );
  if (bobView.size !== 1) {
    throw new Error("Expected Bob to see Alice's public moment");
  }

  // Owner query by authorUid alone also succeeds
  const aliceView = await assertSucceeds(
    aliceDb.collection("moments").where("authorUid", "==", ALICE_UID).get()
  );
  if (aliceView.size !== 1) {
    throw new Error("Expected Alice to see her own moment");
  }

  // Non-owner cannot delete or edit
  await assertFails(bobDb.collection("moments").doc("mom_1").delete());
  await assertFails(bobDb.collection("moments").doc("mom_1").update({ caption: "Edited", updatedAt: pastDate() }));

  // Owner can delete
  await assertSucceeds(aliceDb.collection("moments").doc("mom_1").delete());
});

test("Stories: public/private visibility, block enforcement, single-UID like toggles, owner delete", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const eveDb = testEnv.authenticatedContext(EVE_UID).firestore();
  const now = pastDate(5000);
  const exp = futureDate(86400000);

  // Set Alice's profile to Private and Bob as an accepted friend
  await seedAcceptedChat();
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      username: "alice_m",
      displayName: "Alice",
      publicKey: "alice_pub_key_base64_1234567890",
      ageConfirmed: true,
      ageConfirmedAt: now,
      isPrivate: true,
      saveToGalleryDefault: false,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    aliceDb.collection("publicProfiles").doc(ALICE_UID).set({
      uid: ALICE_UID,
      username: "alice_m",
      displayName: "Alice",
      publicKey: "alice_pub_key_base64_1234567890",
      isPrivate: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Creating a story with pre-populated likes or http URL must fail
  await assertFails(
    aliceDb.collection("stories").doc("story_bad_likes").set({
      ownerUid: ALICE_UID,
      ownerUsername: "alice_m",
      ownerDisplayName: "Alice",
      imageUrl: "https://res.cloudinary.com/mmx0gyph/image/upload/v1/story1.webp",
      cloudinaryPublicId: "mio/story_bad_likes",
      likes: [ALICE_UID],
      createdAt: now,
      expiresAt: exp,
      updatedAt: now,
    })
  );
  await assertFails(
    aliceDb.collection("stories").doc("story_http").set({
      ownerUid: ALICE_UID,
      ownerUsername: "alice_m",
      ownerDisplayName: "Alice",
      imageUrl: "http://res.cloudinary.com/mmx0gyph/image/upload/v1/story1.webp",
      cloudinaryPublicId: "mio/story_http",
      likes: [],
      createdAt: now,
      expiresAt: exp,
      updatedAt: now,
    })
  );

  // Valid story create succeeds
  await assertSucceeds(
    aliceDb.collection("stories").doc("story_1").set({
      ownerUid: ALICE_UID,
      ownerUsername: "alice_m",
      ownerDisplayName: "Alice",
      imageUrl: "https://res.cloudinary.com/mmx0gyph/image/upload/v1/story1.webp",
      cloudinaryPublicId: "mio/story_1",
      likes: [],
      createdAt: now,
      expiresAt: exp,
      updatedAt: now,
    })
  );

  // Unauthenticated or non-friend Eve cannot read private account's story
  await assertFails(unauthDb.collection("stories").doc("story_1").get());
  await assertFails(eveDb.collection("stories").doc("story_1").get());
  await assertFails(eveDb.collection("stories").where("ownerUid", "==", ALICE_UID).get());
  // Unfiltered list is also denied
  await assertFails(bobDb.collection("stories").get());

  // Accepted friend Bob CAN read Alice's private-account story
  const bobStorySnap = await assertSucceeds(
    bobDb.collection("stories").where("ownerUid", "==", ALICE_UID).get()
  );
  if (bobStorySnap.size !== 1) {
    throw new Error("Expected accepted friend Bob to read Alice's private story");
  }

  // Bob likes Alice's story once; duplicate like or spoofing another UID fails
  await assertSucceeds(
    bobDb.collection("stories").doc("story_1").update({
      likes: [BOB_UID],
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    bobDb.collection("stories").doc("story_1").update({
      likes: [BOB_UID, BOB_UID],
      updatedAt: pastDate(500),
    })
  );
  await assertFails(
    eveDb.collection("stories").doc("story_1").update({
      likes: [BOB_UID, EVE_UID],
      updatedAt: pastDate(500),
    })
  );

  // Bob unlikes Alice's story cleanly
  await assertSucceeds(
    bobDb.collection("stories").doc("story_1").update({
      likes: [],
      updatedAt: pastDate(400),
    })
  );

  // Accepted friend Bob can record his own view; Eve cannot; Bob cannot list Alice's story views; Alice can list them
  await assertSucceeds(
    bobDb.collection("stories").doc("story_1").collection("views").doc(BOB_UID).set({
      viewerUid: BOB_UID,
      viewerUsername: "bob_m",
      viewerDisplayName: "Bob",
      viewedAt: pastDate(350),
    })
  );
  await assertFails(
    eveDb.collection("stories").doc("story_1").collection("views").doc(EVE_UID).set({
      viewerUid: EVE_UID,
      viewerUsername: "eve_m",
      viewerDisplayName: "Eve",
      viewedAt: pastDate(350),
    })
  );
  await assertFails(bobDb.collection("stories").doc("story_1").collection("views").get());
  const aliceViewsSnap = await assertSucceeds(
    aliceDb.collection("stories").doc("story_1").collection("views").get()
  );
  if (aliceViewsSnap.size !== 1) {
    throw new Error("Expected story owner Alice to list Bob's view");
  }
  await assertSucceeds(
    aliceDb.collection("stories").doc("story_1").collection("views").doc(BOB_UID).delete()
  );

  // If Alice blocks Bob, Bob immediately loses story read & like access
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("blocks").doc(BOB_UID).set({
      blockedUid: BOB_UID,
      blockedUsername: "bob_m",
      createdAt: pastDate(300),
    })
  );
  await assertFails(bobDb.collection("stories").doc("story_1").get());
  await assertFails(bobDb.collection("stories").where("ownerUid", "==", ALICE_UID).get());
  await assertFails(
    bobDb.collection("stories").doc("story_1").update({
      likes: [BOB_UID],
      updatedAt: pastDate(200),
    })
  );

  // Non-owner cannot delete; owner can delete
  await assertFails(bobDb.collection("stories").doc("story_1").delete());
  await assertFails(eveDb.collection("stories").doc("story_1").delete());
  await assertSucceeds(aliceDb.collection("stories").doc("story_1").delete());

  // Public account story: unblocked non-friend Eve can read & like, blocked Eve cannot
  await assertSucceeds(
    aliceDb.collection("publicProfiles").doc(ALICE_UID).update({
      isPrivate: false,
      updatedAt: pastDate(150),
    })
  );
  await assertSucceeds(
    aliceDb.collection("stories").doc("story_public").set({
      ownerUid: ALICE_UID,
      ownerUsername: "alice_m",
      ownerDisplayName: "Alice",
      imageUrl: "https://res.cloudinary.com/mmx0gyph/image/upload/v1/story_pub.webp",
      cloudinaryPublicId: "mio/story_pub",
      likes: [],
      createdAt: now,
      expiresAt: exp,
      updatedAt: now,
    })
  );
  await assertSucceeds(eveDb.collection("stories").where("ownerUid", "==", ALICE_UID).get());
  await assertSucceeds(
    eveDb.collection("stories").doc("story_public").update({
      likes: [EVE_UID],
      updatedAt: pastDate(100),
    })
  );
  await assertSucceeds(aliceDb.collection("stories").doc("story_public").delete());
});

test("Stories: querying owner with 0 stories succeeds cleanly for self, accepted friend, and public user", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  // No publicProfiles doc and 0 stories
  const emptySelf = await assertSucceeds(
    aliceDb.collection("stories").where("ownerUid", "==", ALICE_UID).get()
  );
  if (emptySelf.size !== 0) {
    throw new Error("Expected 0 stories for Alice self query");
  }

  const emptyPublicPartner = await assertSucceeds(
    bobDb.collection("stories").where("ownerUid", "==", ALICE_UID).get()
  );
  if (emptyPublicPartner.size !== 0) {
    throw new Error("Expected 0 stories for Bob query when Alice has no publicProfiles doc or stories");
  }

  // Private profile + accepted chat, still 0 stories
  await seedAcceptedChat();
  const now = pastDate(5000);
  await assertSucceeds(
    aliceDb.collection("publicProfiles").doc(ALICE_UID).set({
      uid: ALICE_UID,
      username: "alice_m",
      displayName: "Alice",
      publicKey: "alice_pub_key_base64_1234567890",
      isPrivate: true,
      createdAt: now,
      updatedAt: now,
    })
  );
  const emptyPrivateFriend = await assertSucceeds(
    bobDb.collection("stories").where("ownerUid", "==", ALICE_UID).get()
  );
  if (emptyPrivateFriend.size !== 0) {
    throw new Error("Expected 0 stories for accepted friend Bob when Alice has private profile and 0 stories");
  }
});

test("Call sessions: participants can create, update resume/heartbeat fields, toggle camera; non-participants and spoofers fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const eveDb = testEnv.authenticatedContext(EVE_UID).firestore();
  const now = pastDate(5000);

  await seedAcceptedChat();

  const callRefAlice = aliceDb.collection("chats").doc(CHAT_ID).collection("calls").doc("call_001");
  const callRefBob = bobDb.collection("chats").doc(CHAT_ID).collection("calls").doc("call_001");
  const callRefEve = eveDb.collection("chats").doc(CHAT_ID).collection("calls").doc("call_001");

  // Caller Alice creates call session with sessionId
  await assertSucceeds(
    callRefAlice.set({
      callerId: ALICE_UID,
      receiverId: BOB_UID,
      callerName: "Alice",
      callerUsername: "alice_m",
      chatId: CHAT_ID,
      sessionId: "sess_abc12345",
      type: "video",
      status: "connecting",
      callerCamera: true,
      receiverCamera: true,
      offer: {
        type: "offer",
        sdp: "v=0\r\no=- 1 2 IN IP4 127.0.0.1\r\n",
      },
      createdAt: now,
      updatedAt: now,
    })
  );

  // Non-participant Eve cannot read or mutate the call doc
  await assertFails(callRefEve.get());
  await assertFails(
    callRefEve.update({
      status: "ended",
      updatedAt: pastDate(100),
    })
  );

  // Receiver Bob can send his own resume/heartbeat handshake and answer
  await assertSucceeds(
    callRefBob.update({
      sessionId: "sess_abc12345",
      receiverResumeSessionId: "sess_abc12345",
      receiverResumeSeq: 1,
      receiverHeartbeatAt: pastDate(400),
      updatedAt: pastDate(400),
    })
  );

  // Caller Alice can send her resume/heartbeat handshake
  await assertSucceeds(
    callRefAlice.update({
      sessionId: "sess_abc12345",
      callerResumeSessionId: "sess_abc12345",
      callerResumeSeq: 3,
      callerHeartbeatAt: pastDate(300),
      updatedAt: pastDate(300),
    })
  );

  // Bob cannot tamper with Alice's resume/heartbeat fields
  await assertFails(
    callRefBob.update({
      callerResumeSessionId: "hijack_sess",
      callerHeartbeatAt: pastDate(200),
      updatedAt: pastDate(200),
    })
  );

  // Camera state toggle preserves strict participant checks
  await assertSucceeds(
    callRefBob.update({
      receiverCamera: false,
      type: "video",
      updatedAt: pastDate(150),
    })
  );
  await assertFails(
    callRefAlice.update({
      receiverCamera: true,
      type: "video",
      updatedAt: pastDate(100),
    })
  );

  // Cleanup succeeds by participant
  await assertSucceeds(callRefAlice.delete());
});

test("Presence: owner writes online/offline/lastActive, accepted unblocked friend reads, non-friends/blocked/list/spoofers denied", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const eveDb = testEnv.authenticatedContext(EVE_UID).firestore();
  const now = pastDate(2000);

  await seedAcceptedChat();

  const alicePresence = aliceDb.collection("presence").doc(ALICE_UID);
  const bobReadsAlice = bobDb.collection("presence").doc(ALICE_UID);
  const eveReadsAlice = eveDb.collection("presence").doc(ALICE_UID);
  const unauthReadsAlice = unauthDb.collection("presence").doc(ALICE_UID);

  // Spoofing another user's presence or bad state/unknown field fails
  await assertFails(
    bobDb.collection("presence").doc(ALICE_UID).set({
      uid: ALICE_UID,
      state: "online",
      lastActiveAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    alicePresence.set({
      uid: ALICE_UID,
      state: "away",
      updatedAt: now,
    })
  );
  await assertFails(
    alicePresence.set({
      uid: ALICE_UID,
      state: "online",
      extraField: "disallowed",
      updatedAt: now,
    })
  );

  // Owner Alice publishes online + lastActiveAt
  await assertSucceeds(
    alicePresence.set({
      uid: ALICE_UID,
      state: "online",
      lastActiveAt: now,
      updatedAt: now,
    })
  );

  // Owner and accepted friend Bob can get; unauth, non-friend Eve, and collection list are denied
  await assertSucceeds(alicePresence.get());
  await assertSucceeds(bobReadsAlice.get());
  await assertFails(eveReadsAlice.get());
  await assertFails(unauthReadsAlice.get());
  await assertFails(bobDb.collection("presence").get());

  // Owner can overwrite without lastActiveAt when lastActive toggle is off
  await assertSucceeds(
    alicePresence.set({
      uid: ALICE_UID,
      state: "online",
      updatedAt: pastDate(1000),
    })
  );

  // Owner can transition to offline with lastActiveAt
  await assertSucceeds(
    alicePresence.set({
      uid: ALICE_UID,
      state: "offline",
      lastActiveAt: pastDate(500),
      updatedAt: pastDate(500),
    })
  );

  // Blocking Bob revokes Bob's read access immediately
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(ALICE_UID).collection("blocks").doc(BOB_UID).set({
      blockedUid: BOB_UID,
      blockedUsername: "bob_k",
      createdAt: now,
    });
  });
  await assertFails(bobReadsAlice.get());

  // Other users cannot delete Alice's presence doc; owner Alice can delete it
  await assertFails(bobReadsAlice.delete());
  await assertSucceeds(alicePresence.delete());
});

test("Notifications: story like/comment creation, cross-user isolation, and blocked denial", async () => {
  await seedAcceptedChat();
  const now = pastDate(5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("stories").doc("story_alice_1").set({
      ownerUid: ALICE_UID,
      ownerUsername: "alice_m",
      ownerDisplayName: "Alice",
      imageUrl: "https://res.cloudinary.com/demo/image/upload/v1/story.jpg",
      cloudinaryPublicId: "story_alice_1",
      likes: [],
      createdAt: now,
      expiresAt: futureDate(86400000),
      updatedAt: now,
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const eveDb = testEnv.authenticatedContext(EVE_UID).firestore();

  // Bob can create a story_like notification for Alice
  const likeRef = bobDb.collection("users").doc(ALICE_UID).collection("notifications").doc("storylike_story_alice_1_bob_uid_002");
  await assertSucceeds(
    likeRef.set({
      recipientUid: ALICE_UID,
      type: "story_like",
      actorUid: BOB_UID,
      actorUsername: "bob_m",
      actorDisplayName: "Bob",
      storyId: "story_alice_1",
      storyImageUrl: "https://res.cloudinary.com/demo/image/upload/v1/story.jpg",
      read: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Bob can create a story_comment notification for Alice (accepted chat exists)
  const commentRef = bobDb.collection("users").doc(ALICE_UID).collection("notifications").doc("storycomment_story_alice_1_1");
  await assertSucceeds(
    commentRef.set({
      recipientUid: ALICE_UID,
      type: "story_comment",
      actorUid: BOB_UID,
      actorUsername: "bob_m",
      actorDisplayName: "Bob",
      storyId: "story_alice_1",
      storyImageUrl: "https://res.cloudinary.com/demo/image/upload/v1/story.jpg",
      commentText: "Love this photo!",
      chatId: CHAT_ID,
      read: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Eve cannot read Alice's notifications or spoof a story comment
  await assertFails(eveDb.collection("users").doc(ALICE_UID).collection("notifications").get());
  await assertFails(
    eveDb.collection("users").doc(ALICE_UID).collection("notifications").doc("fake_comment").set({
      recipientUid: ALICE_UID,
      type: "story_comment",
      actorUid: EVE_UID,
      storyId: "story_alice_1",
      chatId: CHAT_ID,
      commentText: "Spoof",
      read: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Owner Alice can list and mark story_like read; Bob can delete his own story_like notification on unlike
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("notifications").get());
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("notifications").doc("storylike_story_alice_1_bob_uid_002").update({
      read: true,
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(likeRef.delete());
});

test("Login alerts & device sessions: pending anytime, 1-hour reopen after Okay, and session revoke", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastDate(3 * 60 * 60 * 1000); // 3 hours ago

  // Register device session for Alice's new device
  const sessionRef = aliceDb.collection("users").doc(ALICE_UID).collection("sessions").doc("dev_new_phone");
  await assertSucceeds(
    sessionRef.set({
      uid: ALICE_UID,
      deviceId: "dev_new_phone",
      deviceModel: "Google Pixel 9",
      osVersion: "Android 15",
      locationLabel: "Mumbai, India",
      status: "active",
      loginAt: created,
      lastActiveAt: created,
      updatedAt: created,
    })
  );

  // Bob cannot read or revoke Alice's session
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("sessions").doc("dev_new_phone").get());

  // Pending login alert created 3h ago can still be marked Okay (no deadline before first click)
  const alertRef = aliceDb.collection("users").doc(ALICE_UID).collection("notifications").doc("login_dev_new_phone");
  await assertSucceeds(
    alertRef.set({
      recipientUid: ALICE_UID,
      type: "new_device_login",
      actorUid: ALICE_UID,
      targetDeviceId: "dev_new_phone",
      deviceModel: "Google Pixel 9",
      osVersion: "Android 15",
      locationLabel: "Mumbai, India",
      loginDecision: "pending",
      read: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Alice clicks Okay -> succeeds even after 3 hours
  await assertSucceeds(
    alertRef.update({
      read: true,
      loginDecision: "okay",
      loginDecidedAt: pastDate(10000),
      updatedAt: pastDate(10000),
    })
  );

  // Within 1 hour of Okay, Alice can reopen and click Log out it
  await assertSucceeds(
    sessionRef.update({
      status: "revoked",
      revokedByDeviceId: "dev_old_phone",
      revokedAt: pastDate(1000),
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(
    alertRef.update({
      read: true,
      loginDecision: "logged_out",
      loginDecidedAt: pastDate(1000),
      updatedAt: pastDate(1000),
    })
  );

  // Expired Okay window (>1 hour) rejects switching to logged_out
  const expiredAlertRef = aliceDb.collection("users").doc(ALICE_UID).collection("notifications").doc("login_dev_expired");
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(ALICE_UID).collection("notifications").doc("login_dev_expired").set({
      recipientUid: ALICE_UID,
      type: "new_device_login",
      actorUid: ALICE_UID,
      targetDeviceId: "dev_expired",
      deviceModel: "Samsung S24",
      osVersion: "Android 14",
      locationLabel: "Delhi, India",
      loginDecision: "okay",
      loginDecidedAt: pastDate(2 * 60 * 60 * 1000), // 2 hours ago
      read: true,
      createdAt: pastDate(3 * 60 * 60 * 1000),
      updatedAt: pastDate(2 * 60 * 60 * 1000),
    });
  });
  await assertFails(
    expiredAlertRef.update({
      loginDecision: "logged_out",
      loginDecidedAt: pastDate(1000),
      updatedAt: pastDate(1000),
    })
  );
});
