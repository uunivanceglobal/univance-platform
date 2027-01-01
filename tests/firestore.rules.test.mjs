import fs from "node:fs";
import { after, beforeEach, test } from "node:test";
import { doc, getDoc, setDoc, updateDoc } from "firebase/firestore";
import { ref as storageRef, uploadString, getBytes } from "firebase/storage";
import { assertFails, assertSucceeds, initializeTestEnvironment } from "@firebase/rules-unit-testing";

const rules = fs.readFileSync(new URL("../firestore.rules", import.meta.url), "utf8");
const env = await initializeTestEnvironment({
  projectId: "demo-univance",
  firestore: { rules },
  storage: { rules: fs.readFileSync(new URL("../firebase/storage.rules", import.meta.url), "utf8") }
});

after(async () => env.cleanup());
beforeEach(async () => {
  await env.clearFirestore();
  await env.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await setDoc(doc(db, "admins/contentAdmin"), { role: "content", active: true, permissions: ["content"] });
    await setDoc(doc(db, "admins/supportAdmin"), { role: "support", active: true, permissions: ["support"] });
    await setDoc(doc(db, "admins/ticketAdmin"), { role: "ticketing", active: true, permissions: ["ticketing"] });
    await setDoc(doc(db, "admins/superAdmin"), { role: "super_admin", active: true, permissions: ["*"] });
    await setDoc(doc(db, "users/user1"), { email: "user1@example.com", displayName: "User One", entitlements: { upgraded: false } });
    await setDoc(doc(db, "users/user2"), { email: "user2@example.com", displayName: "User Two" });
    await setDoc(doc(db, "tickets/ticket1"), { ownerUid: "user1", status: "submitted" });
    await setDoc(doc(db, "supportTickets/support1"), { ownerUid: "user1", status: "open" });
    await setDoc(doc(db, "supportTickets/support1/messages/message1"), { senderUid: "user1", body: "Help" });
    await setDoc(doc(db, "catalog/catalog1"), { title: "Published item", status: "published" });
    await setDoc(doc(db, "auditLogs/log1"), { actorUid: "superAdmin", action: "test" });
    await setDoc(doc(db, "notifications/notice1"), { ownerUid: "user1", title: "Update", read: false });
  });
});

test("users can create their own limited profile but cannot grant themselves upgrade access", async () => {
  const db = env.authenticatedContext("newUser", { email: "new@example.com" }).firestore();
  await assertSucceeds(setDoc(doc(db, "users/newUser"), {
    email: "new@example.com", displayName: "New User", photoURL: "", language: "English",
    createdAt: new Date(), updatedAt: new Date()
  }));
  const ownerDb = env.authenticatedContext("user1", { email: "user1@example.com" }).firestore();
  await assertFails(updateDoc(doc(ownerDb, "users/user1"), { "entitlements.upgraded": true }));
  await assertSucceeds(updateDoc(doc(ownerDb, "users/user1"), { bio: "Optional profile details", country: "Pakistan" }));
});

test("ticket and support records are visible only to their owner or correctly scoped admins", async () => {
  const owner = env.authenticatedContext("user1").firestore();
  const other = env.authenticatedContext("user2").firestore();
  const ticketAdmin = env.authenticatedContext("ticketAdmin").firestore();
  const supportAdmin = env.authenticatedContext("supportAdmin").firestore();
  const contentAdmin = env.authenticatedContext("contentAdmin").firestore();
  await assertSucceeds(getDoc(doc(owner, "tickets/ticket1")));
  await assertFails(getDoc(doc(other, "tickets/ticket1")));
  await assertSucceeds(getDoc(doc(ticketAdmin, "tickets/ticket1")));
  await assertFails(getDoc(doc(contentAdmin, "tickets/ticket1")));
  await assertSucceeds(getDoc(doc(owner, "supportTickets/support1/messages/message1")));
  await assertFails(getDoc(doc(other, "supportTickets/support1/messages/message1")));
  await assertSucceeds(getDoc(doc(supportAdmin, "supportTickets/support1/messages/message1")));
  await assertFails(getDoc(doc(ticketAdmin, "supportTickets/support1/messages/message1")));
});

test("published content is readable but privileged writes remain server-only", async () => {
  const publicDb = env.unauthenticatedContext().firestore();
  const contentAdmin = env.authenticatedContext("contentAdmin").firestore();
  await assertSucceeds(getDoc(doc(publicDb, "catalog/catalog1")));
  await assertSucceeds(getDoc(doc(contentAdmin, "catalog/catalog1")));
  await assertFails(setDoc(doc(contentAdmin, "catalog/newItem"), { title: "No direct write", status: "published" }));
});

test("only Super Admin can inspect audit logs and aggregate analytics", async () => {
  const superDb = env.authenticatedContext("superAdmin").firestore();
  const contentDb = env.authenticatedContext("contentAdmin").firestore();
  await assertSucceeds(getDoc(doc(superDb, "auditLogs/log1")));
  await assertFails(getDoc(doc(contentDb, "auditLogs/log1")));
  await assertSucceeds(getDoc(doc(superDb, "analyticsDaily/2027-01-01")));
  await assertFails(getDoc(doc(contentDb, "analyticsDaily/2027-01-01")));
});

test("notification owner can mark read but cannot alter notification content", async () => {
  const owner = env.authenticatedContext("user1").firestore();
  const other = env.authenticatedContext("user2").firestore();
  await assertSucceeds(updateDoc(doc(owner, "notifications/notice1"), { read: true }));
  await assertFails(updateDoc(doc(owner, "notifications/notice1"), { title: "Forged notice" }));
  await assertFails(getDoc(doc(other, "notifications/notice1")));
});

test("support attachments are limited to owners and support-scoped admins", async () => {
  const ownerStorage = env.authenticatedContext("user1").storage();
  const otherStorage = env.authenticatedContext("user2").storage();
  const supportStorage = env.authenticatedContext("supportAdmin").storage();
  const ticketStorage = env.authenticatedContext("ticketAdmin").storage();
  const fileRef = storageRef(ownerStorage, "support/user1/attachment.png");
  await assertSucceeds(uploadString(fileRef, "aGVsbG8=", "base64", { contentType: "image/png" }));
  await assertSucceeds(getBytes(fileRef));
  await assertFails(getBytes(storageRef(otherStorage, "support/user1/attachment.png")));
  await assertSucceeds(getBytes(storageRef(supportStorage, "support/user1/attachment.png")));
  await assertFails(getBytes(storageRef(ticketStorage, "support/user1/attachment.png")));
  await assertFails(uploadString(storageRef(ownerStorage, "support/user1/file.txt"), "plain text"));
});

test("managed content images can only be uploaded by content-scoped admins", async () => {
  const contentStorage = env.authenticatedContext("contentAdmin").storage();
  const supportStorage = env.authenticatedContext("supportAdmin").storage();
  const userStorage = env.authenticatedContext("user1").storage();
  const image = "managed-content/contentAdmin/brand.png";
  await assertSucceeds(uploadString(storageRef(contentStorage, image), "aGVsbG8=", "base64", { contentType: "image/png" }));
  await assertFails(uploadString(storageRef(supportStorage, "managed-content/supportAdmin/brand.png"), "aGVsbG8=", "base64", { contentType: "image/png" }));
  await assertFails(uploadString(storageRef(userStorage, "managed-content/user1/brand.png"), "aGVsbG8=", "base64", { contentType: "image/png" }));
});
