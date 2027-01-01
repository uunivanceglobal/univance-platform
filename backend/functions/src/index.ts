import { initializeApp } from "firebase-admin/app";
import { getAuth } from "firebase-admin/auth";
import { getStorage } from "firebase-admin/storage";
import { getMessaging } from "firebase-admin/messaging";
import { createHash } from "node:crypto";
import { getFirestore, FieldValue } from "firebase-admin/firestore";
import { defineString } from "firebase-functions/params";
import { HttpsError, onCall } from "firebase-functions/v2/https";

initializeApp();
const db = getFirestore();
const superAdminUid = defineString("UNIVANCE_SUPER_ADMIN_UID");
type CallableRequest = { auth?: { uid: string; token: Record<string, unknown> } | null; data?: any };

function requireAuth(request: CallableRequest): string {
  if (!request.auth?.uid) throw new HttpsError("unauthenticated", "Please sign in first.");
  return request.auth.uid;
}
async function requireAdmin(uid: string, superOnly = false, permission?: string): Promise<void> {
  const snap = await db.collection("admins").doc(uid).get();
  if (!snap.exists || snap.get("active") !== true) {
    throw new HttpsError("permission-denied", "Active administrator access required.");
  }
  const role = snap.get("role");
  const permissions = snap.get("permissions");
  if (role === "super_admin") return;
  if (superOnly) throw new HttpsError("permission-denied", "Super Admin access required.");
  if (permission && (!Array.isArray(permissions) || (!permissions.includes("*") && !permissions.includes(permission)))) {
    throw new HttpsError("permission-denied", "You do not have permission for this action.");
  }
}
function cleanText(value: unknown, max: number): string {
  if (typeof value !== "string") return "";
  return value.trim().replace(/[\u0000-\u0008\u000B\u000C\u000E-\u001F]/g, "").slice(0, max);
}
async function audit(actorUid: string, action: string, targetId: string, metadata: Record<string, unknown> = {}) {
  await db.collection("auditLogs").add({ actorUid, action, targetId, metadata, createdAt: FieldValue.serverTimestamp() });
}

export const bootstrapSuperAdmin = onCall(async (request) => {
  const uid = requireAuth(request);
  const configuredUid = superAdminUid.value();
  if (!configuredUid || uid !== configuredUid) throw new HttpsError("permission-denied", "This account is not authorized for initial setup.");
  const ref = db.collection("admins").doc(uid);
  await db.runTransaction(async (tx) => {
    const existing = await tx.get(ref);
    if (existing.exists && existing.get("role") !== "super_admin") {
      throw new HttpsError("failed-precondition", "An administrator record already exists.");
    }
    tx.set(ref, { role: "super_admin", permissions: ["*"], active: true, createdAt: FieldValue.serverTimestamp() }, { merge: true });
    tx.set(db.collection("auditLogs").doc(), { actorUid: uid, action: "bootstrap_super_admin", targetUid: uid, createdAt: FieldValue.serverTimestamp() });
  });
  return { ok: true };
});

export const setAdmin = onCall(async (request) => {
  const actorUid = requireAuth(request);
  await requireAdmin(actorUid, true);
  const targetUid = cleanText(request.data?.uid, 128);
  const role = request.data?.role;
  const permissions = Array.isArray(request.data?.permissions)
    ? request.data.permissions.filter((p: unknown) => typeof p === "string").map((p: string) => cleanText(p, 60)).filter(Boolean).slice(0, 30)
    : [];
  const active = request.data?.active !== false;
  if (!targetUid || targetUid === actorUid || targetUid === superAdminUid.value()
      || !["admin", "support", "content", "ticketing"].includes(role)) {
    throw new HttpsError("invalid-argument", "A valid non-Super-Admin target UID and restricted role are required.");
  }
  const ref = db.collection("admins").doc(targetUid);
  await db.runTransaction(async (tx) => {
    const existing = await tx.get(ref);
    if (existing.exists && existing.get("role") === "super_admin") {
      throw new HttpsError("permission-denied", "The Super Admin account is protected.");
    }
    tx.set(ref, { role, permissions, active, updatedAt: FieldValue.serverTimestamp(), updatedBy: actorUid }, { merge: true });
    tx.set(db.collection("auditLogs").doc(), { actorUid, action: "set_admin", targetUid, role, permissions, active, createdAt: FieldValue.serverTimestamp() });
  });
  return { ok: true };
});

export const recordUsageMetric = onCall(async (request) => {
  const uid = requireAuth(request);
  const eventName = cleanText(request.data?.eventName, 50);
  if (!/^[a-z0-9_]{1,50}$/.test(eventName)) throw new HttpsError("invalid-argument", "Invalid analytics event.");
  const day = new Date().toISOString().slice(0, 10);
  const ref = db.collection("analyticsDaily").doc(day);
  const activeUserRef = ref.collection("activeUsers").doc(uid);
  await db.runTransaction(async (tx) => {
    const [existing, activeUser] = await Promise.all([tx.get(ref), tx.get(activeUserRef)]);
    if (existing.exists) {
      const update: Record<string, unknown> = {
        ["counts." + eventName]: FieldValue.increment(1),
        updatedAt: FieldValue.serverTimestamp()
      };
      if (!activeUser.exists) update.activeUsers = FieldValue.increment(1);
      tx.update(ref, update);
    } else {
      tx.set(ref, { date: day, counts: { [eventName]: 1 }, activeUsers: 1, updatedAt: FieldValue.serverTimestamp() });
    }
    if (!activeUser.exists) tx.set(activeUserRef, { createdAt: FieldValue.serverTimestamp() });
  });
  return { ok: true };
});

export const registerDeviceToken = onCall(async (request) => {
  const uid = requireAuth(request);
  const token = cleanText(request.data?.token, 4096);
  const platform = request.data?.platform === "android" ? "android" : "unknown";
  if (token.length < 40 || /\\s/.test(token)) throw new HttpsError("invalid-argument", "A valid messaging token is required.");
  const tokenId = createHash("sha256").update(token).digest("hex");
  await db.collection("users").doc(uid).collection("devices").doc(tokenId).set({
    token, platform, updatedAt: FieldValue.serverTimestamp()
  }, { merge: true });
  await getMessaging().subscribeToTopic([token], "univance_all");
  return { ok: true };
});

async function sendUserPush(uid: string, title: string, body: string, data: Record<string, string> = {}) {
  const devices = await db.collection("users").doc(uid).collection("devices").get();
  const valid = devices.docs.filter(d => typeof d.get("token") === "string" && d.get("token").length > 0);
  for (let offset = 0; offset < valid.length; offset += 500) {
    const batch = valid.slice(offset, offset + 500);
    const tokens = batch.map(d => d.get("token") as string);
    try {
      const result = await getMessaging().sendEachForMulticast({
        tokens, notification: { title, body }, data,
        android: { notification: { clickAction: "OPEN_NOTIFICATIONS" } }
      });
      const invalid = result.responses.map((r, i) =>
        (!r.success && r.error?.code === "messaging/registration-token-not-registered") ? batch[i] : null
      ).filter(Boolean);
      await Promise.all(invalid.map(d => d!.ref.delete()));
    } catch (error) {
      console.error("Univance push delivery failed", error);
    }
  }
}

export const sendBroadcastNotification = onCall(async (request) => {
  const uid = requireAuth(request);
  await requireAdmin(uid, false, "notifications");
  const title = cleanText(request.data?.title, 90);
  const body = cleanText(request.data?.body, 400);
  if (!title || body.length < 5) throw new HttpsError("invalid-argument", "A title and a meaningful notification message are required.");
  const users = await db.collection("users").select("email").get();
  for (let offset = 0; offset < users.docs.length; offset += 450) {
    const batch = db.batch();
    users.docs.slice(offset, offset + 450).forEach((user) => {
      batch.set(db.collection("notifications").doc(), {
        ownerUid: user.id, type: "broadcast", title, body, read: false,
        createdBy: uid, createdAt: FieldValue.serverTimestamp()
      });
    });
    await batch.commit();
  }
  try {
    await getMessaging().send({ topic: "univance_all", notification: { title, body }, data: { type: "broadcast" }, android: { notification: { clickAction: "OPEN_NOTIFICATIONS" } } });
  } catch (error) {
    console.error("Univance broadcast push failed", error);
  }
  await audit(uid, "broadcast_notification", "users", { recipients: users.size, title });
  return { ok: true, recipients: users.size };
});

export const setUserUpgradeEntitlement = onCall(async (request) => {
  const actorUid = requireAuth(request);
  await requireAdmin(actorUid, true);
  const targetUid = cleanText(request.data?.uid, 128);
  const upgraded = request.data?.upgraded === true;
  if (!targetUid || targetUid === actorUid || targetUid === superAdminUid.value()) throw new HttpsError("invalid-argument", "A valid non-Super-Admin user UID is required.");
  const ref = db.collection("users").doc(targetUid);
  const user = await ref.get();
  if (!user.exists) throw new HttpsError("not-found", "User profile not found.");
  await ref.set({ entitlements: { ...(user.get("entitlements") || {}), upgraded }, updatedAt: FieldValue.serverTimestamp() }, { merge: true });
  await audit(actorUid, "user_upgrade_entitlement_changed", targetUid, { upgraded });
  return { ok: true, upgraded };
});

export const setUserAccountDisabled = onCall(async (request) => {
  const actorUid = requireAuth(request);
  await requireAdmin(actorUid, true);
  const targetUid = cleanText(request.data?.uid, 128);
  const disabled = request.data?.disabled === true;
  if (!targetUid || targetUid === actorUid || targetUid === superAdminUid.value()) throw new HttpsError("invalid-argument", "The Super Admin account is protected.");
  try {
    await getAuth().updateUser(targetUid, { disabled });
    if (disabled) await getAuth().revokeRefreshTokens(targetUid);
  } catch {
    throw new HttpsError("not-found", "Firebase Auth user not found.");
  }
  await db.collection("users").doc(targetUid).set({ accountStatus: disabled ? "disabled" : "active", updatedAt: FieldValue.serverTimestamp() }, { merge: true });
  await audit(actorUid, "user_account_status_changed", targetUid, { disabled });
  return { ok: true, disabled };
});

export const submitTicketRequest = onCall(async (request) => {
  const uid = requireAuth(request);
  const user = await db.collection("users").doc(uid).get();
  if (user.get("entitlements.upgraded") !== true) throw new HttpsError("failed-precondition", "Ticket requests require an upgraded account.");
  const departureCity = cleanText(request.data?.departureCity, 100);
  const destinationCity = cleanText(request.data?.destinationCity, 100);
  const travelDate = cleanText(request.data?.travelDate, 20);
  const parsedTravelDate = new Date(travelDate + "T00:00:00.000Z");
  const validTravelDate = /^\\d{4}-\\d{2}-\\d{2}$/.test(travelDate)
    && !Number.isNaN(parsedTravelDate.getTime())
    && parsedTravelDate.toISOString().slice(0, 10) === travelDate;
  const passengers = Number(request.data?.passengers);
  const pickupRequired = request.data?.pickupRequired === true;
  const pickupAddress = cleanText(request.data?.pickupAddress, 500);
  const contact = cleanText(request.data?.contact, 100);
  const notes = cleanText(request.data?.notes, 1000);
  if (!departureCity || !destinationCity || departureCity === destinationCity || !/^\d{4}-\d{2}-\d{2}$/.test(travelDate)
      || !Number.isInteger(passengers) || passengers < 1 || passengers > 12 || !contact || (pickupRequired && !pickupAddress)) {
    throw new HttpsError("invalid-argument", "Please provide valid travel request details.");
  }
  const ref = db.collection("tickets").doc();
  const reference = "UNI-" + ref.id.slice(0, 8).toUpperCase();
  await ref.set({ ownerUid: uid, reference, departureCity, destinationCity, travelDate, passengers, pickupRequired,
    ...(pickupRequired ? { pickupAddress } : {}), contact, notes, status: "submitted",
    createdAt: FieldValue.serverTimestamp(), updatedAt: FieldValue.serverTimestamp() });
  return { ticketId: ref.id, reference, status: "submitted" };
});

export const joinActivity = onCall(async (request) => {
  const uid = requireAuth(request);
  const activityId = cleanText(request.data?.activityId, 128).replace(/[^a-zA-Z0-9_-]/g, "");
  if (!activityId) throw new HttpsError("invalid-argument", "An activity ID is required.");
  const activity = await db.collection("activities").doc(activityId).get();
  if (!activity.exists || activity.get("status") !== "published") throw new HttpsError("not-found", "This activity is not available.");
  const ref = db.collection("activityParticipations").doc(activityId + "_" + uid);
  const joined = await db.runTransaction(async (tx) => {
    const existing = await tx.get(ref);
    if (existing.exists) return false;
    tx.set(ref, { activityId, ownerUid: uid, status: "joined", joinedAt: FieldValue.serverTimestamp() });
    return true;
  });
  return { ok: true, joined, status: joined ? "joined" : "already_joined" };
});

export const createSupportRequest = onCall(async (request) => {
  const uid = requireAuth(request);
  const subject = cleanText(request.data?.subject, 140);
  const category = cleanText(request.data?.category, 60);
  const description = cleanText(request.data?.description, 4000);
  if (!subject || !category || description.length < 10) throw new HttpsError("invalid-argument", "Subject, category and a detailed description are required.");
  const ref = db.collection("supportTickets").doc();
  const reference = "SUP-" + ref.id.slice(0, 8).toUpperCase();
  await ref.set({ ownerUid: uid, reference, subject, category, status: "open", createdAt: FieldValue.serverTimestamp(), updatedAt: FieldValue.serverTimestamp() });
  const firstMessage = await ref.collection("messages").add({ senderUid: uid, body: description, attachments: [], createdAt: FieldValue.serverTimestamp() });
  return { ticketId: ref.id, messageId: firstMessage.id, reference, status: "open" };
});

export const attachSupportFile = onCall(async (request) => {
  const uid = requireAuth(request);
  const ticketId = cleanText(request.data?.ticketId, 128);
  const messageId = cleanText(request.data?.messageId, 128);
  const storagePath = cleanText(request.data?.storagePath, 500);
  const fileName = cleanText(request.data?.fileName, 180);
  if (!ticketId || !messageId || !storagePath.startsWith("support/" + uid + "/")) {
    throw new HttpsError("invalid-argument", "Invalid support attachment target.");
  }
  const ticketRef = db.collection("supportTickets").doc(ticketId);
  const ticket = await ticketRef.get();
  if (!ticket.exists || ticket.get("ownerUid") !== uid) throw new HttpsError("permission-denied", "You cannot attach files to this support request.");
  const file = getStorage().bucket().file(storagePath);
  const [exists] = await file.exists();
  if (!exists) throw new HttpsError("not-found", "Uploaded file was not found.");
  const [metadata] = await file.getMetadata();
  const size = Number(metadata.size || 0);
  const contentType = String(metadata.contentType || "");
  if (size <= 0 || size >= 10 * 1024 * 1024 || !/^(image\/.*|application\/pdf)$/.test(contentType)) {
    throw new HttpsError("invalid-argument", "Attachment must be an image or PDF under 10 MB.");
  }
  const messageRef = ticketRef.collection("messages").doc(messageId);
  const message = await messageRef.get();
  if (!message.exists || message.get("senderUid") !== uid) throw new HttpsError("permission-denied", "Attachment must belong to your own support message.");
  await messageRef.update({ attachments: FieldValue.arrayUnion({ storagePath, fileName, contentType, size }) });
  return { ok: true };
});

export const replyToSupportTicket = onCall(async (request) => {
  const uid = requireAuth(request);
  const ticketId = cleanText(request.data?.ticketId, 128);
  const body = cleanText(request.data?.body, 4000);
  if (!ticketId || body.length < 1) throw new HttpsError("invalid-argument", "Ticket and reply are required.");
  const ref = db.collection("supportTickets").doc(ticketId);
  const snap = await ref.get();
  if (!snap.exists) throw new HttpsError("not-found", "Support ticket not found.");
  const isOwner = snap.get("ownerUid") === uid;
  if (!isOwner) await requireAdmin(uid, false, "support");
  if (snap.get("status") === "closed") throw new HttpsError("failed-precondition", "This support ticket is closed.");
  await ref.collection("messages").add({ senderUid: uid, body, createdAt: FieldValue.serverTimestamp() });
  await ref.update({ updatedAt: FieldValue.serverTimestamp() });
  if (!isOwner) {
    await audit(uid, "support_reply", ticketId);
    await db.collection("notifications").add({ ownerUid: snap.get("ownerUid"), type: "support_reply", title: "Support replied", body: "There is a new reply to your support request.", read: false, createdAt: FieldValue.serverTimestamp() });
    await sendUserPush(snap.get("ownerUid"), "Support replied", "There is a new reply to your support request.", { type: "support_reply", ticketId });
  }
  return { ok: true };
});

export const setSupportTicketStatus = onCall(async (request) => {
  const uid = requireAuth(request);
  await requireAdmin(uid, false, "support");
  const ticketId = cleanText(request.data?.ticketId, 128);
  const status = cleanText(request.data?.status, 30);
  if (!ticketId || !["open", "in_progress", "closed"].includes(status)) throw new HttpsError("invalid-argument", "Invalid support status.");
  const ref = db.collection("supportTickets").doc(ticketId);
  const ticket = await ref.get();
  if (!ticket.exists) throw new HttpsError("not-found", "Support request not found.");
  await ref.update({ status, updatedAt: FieldValue.serverTimestamp(), updatedBy: uid });
  await db.collection("notifications").add({
    ownerUid: ticket.get("ownerUid"), type: "support_status", title: "Support request updated",
    body: "Your support request status is now " + status.replace("_", " ") + ".",
    read: false, createdAt: FieldValue.serverTimestamp()
  });
  await sendUserPush(ticket.get("ownerUid"), "Support request updated", "Your support request status is now " + status.replace("_", " ") + ".", { type: "support_status", ticketId });
  await audit(uid, "support_status_changed", ticketId, { status });
  return { ok: true, status };
});

export const setTicketStatus = onCall(async (request) => {
  const uid = requireAuth(request);
  await requireAdmin(uid, false, "ticketing");
  const ticketId = cleanText(request.data?.ticketId, 128);
  const status = request.data?.status;
  if (!ticketId || !["under_review", "approved", "rejected", "completed"].includes(status)) throw new HttpsError("invalid-argument", "Invalid ticket or status.");
  const ref = db.collection("tickets").doc(ticketId);
  await db.runTransaction(async (tx) => {
    const ticket = await tx.get(ref);
    if (!ticket.exists) throw new HttpsError("not-found", "Ticket request not found.");
    tx.update(ref, { status, updatedAt: FieldValue.serverTimestamp(), reviewedBy: uid });
    tx.set(db.collection("auditLogs").doc(), { actorUid: uid, action: "ticket_status_changed", targetId: ticketId, previousStatus: ticket.get("status"), status, createdAt: FieldValue.serverTimestamp() });
    tx.set(db.collection("notifications").doc(), { ownerUid: ticket.get("ownerUid"), type: "ticket_status", title: "Ticket request updated", body: "Your request status is now " + status.replace("_", " ") + ".", read: false, createdAt: FieldValue.serverTimestamp() });
  });
  const ticket = await ref.get();
  await sendUserPush(ticket.get("ownerUid"), "Ticket request updated", "Your request status is now " + status.replace("_", " ") + ".", { type: "ticket_status", ticketId });
  return { ok: true };
});

export const setAppUpdateConfig = onCall(async (request) => {
  const uid = requireAuth(request);
  await requireAdmin(uid, true);
  const minimumVersionCode = Number(request.data?.minimumVersionCode);
  const latestVersionName = cleanText(request.data?.latestVersionName, 30);
  const updateUrl = cleanText(request.data?.updateUrl, 1000);
  const message = cleanText(request.data?.message, 300);
  const forceUpdate = request.data?.forceUpdate === true;
  if (!Number.isInteger(minimumVersionCode) || minimumVersionCode < 1 || !latestVersionName || !updateUrl.startsWith("https://")) {
    throw new HttpsError("invalid-argument", "A valid version, HTTPS update URL and message are required.");
  }
  await db.collection("appConfig").doc("current").set({
    minimumVersionCode, latestVersionName, updateUrl, message, forceUpdate,
    updatedBy: uid, updatedAt: FieldValue.serverTimestamp()
  }, { merge: true });
  await audit(uid, "app_update_config_changed", "current", { minimumVersionCode, latestVersionName, forceUpdate });
  return { ok: true };
});

export const publishAnnouncement = onCall(async (request) => {
  const uid = requireAuth(request);
  await requireAdmin(uid, false, "content");
  const text = cleanText(request.data?.text, 220);
  if (!text) throw new HttpsError("invalid-argument", "Announcement text is required.");
  await db.runTransaction(async (tx) => {
    const active = await tx.get(db.collection("announcements").where("active", "==", true));
    active.docs.forEach((doc) => tx.update(doc.ref, { active: false, replacedAt: FieldValue.serverTimestamp() }));
    const next = db.collection("announcements").doc();
    tx.set(next, { text, active: true, createdBy: uid, createdAt: FieldValue.serverTimestamp() });
    tx.set(db.collection("auditLogs").doc(), { actorUid: uid, action: "publish_announcement", targetId: next.id, createdAt: FieldValue.serverTimestamp() });
  });
  return { ok: true };
});

const managedCollections = ["brands", "catalog", "promotions", "activities", "liveDestinations", "opportunities"] as const;
export const saveManagedContent = onCall(async (request) => {
  const uid = requireAuth(request);
  await requireAdmin(uid, false, "content");
  const collectionName = cleanText(request.data?.collection, 40);
  if (!managedCollections.includes(collectionName as typeof managedCollections[number])) throw new HttpsError("invalid-argument", "Unsupported content collection.");
  const data = request.data?.item;
  if (!data || typeof data !== "object" || Array.isArray(data)) throw new HttpsError("invalid-argument", "Content item is required.");
  const allowed = ["title", "description", "imageUrl", "status", "enabled", "brand", "category", "destinationUrl", "startsAt", "endsAt", "sortOrder", "price", "currency", "availability", "sku"];
  const item: Record<string, unknown> = {};
  for (const key of allowed) {
    const value = data[key];
    if (typeof value === "string") item[key] = cleanText(value, key === "description" ? 1200 : 500);
    else if (typeof value === "boolean" || (typeof value === "number" && Number.isFinite(value))) item[key] = value;
  }
  if (!cleanText(item.title, 120)) throw new HttpsError("invalid-argument", "A title is required.");
  if (collectionName === "brands") item.enabled = item.status === "published";
  const itemId = cleanText(request.data?.itemId, 128);
  const ref = itemId ? db.collection(collectionName).doc(itemId) : db.collection(collectionName).doc();
  await ref.set({ ...item, updatedBy: uid, updatedAt: FieldValue.serverTimestamp(), ...(itemId ? {} : { createdAt: FieldValue.serverTimestamp() }) }, { merge: true });
  await audit(uid, "save_managed_content", ref.id, { collection: collectionName, status: item.status });
  return { id: ref.id, ok: true };
});

export const seedBrandDirectory = onCall(async (request) => {
  const uid = requireAuth(request);
  await requireAdmin(uid, true);
  const brands = [
    ["Apple", "Technology", "apple.com"], ["Samsung", "Technology", "samsung.com"],
    ["Sony", "Electronics", "sony.com"], ["LG", "Electronics", "lg.com"],
    ["Bosch", "Home appliances", "bosch.com"], ["Nike", "Sportswear", "nike.com"],
    ["Adidas", "Sportswear", "adidas.com"], ["Lenovo", "Computers", "lenovo.com"],
    ["HP", "Computers", "hp.com"], ["Dell", "Computers", "dell.com"],
    ["Xiaomi", "Technology", "mi.com"], ["Huawei", "Technology", "huawei.com"],
    ["Microsoft", "Software and technology", "microsoft.com"], ["Google", "Technology", "google.com"]
  ];
  const existing = await db.collection("brands").get();
  if (!existing.empty) return { ok: true, seeded: 0, reason: "Brand directory already contains entries." };
  const batch = db.batch();
  brands.forEach(([title, category, domain]) => {
    const ref = db.collection("brands").doc();
    batch.set(ref, {
      title, category, enabled: true, status: "published", directoryOnly: true,
      imageUrl: "https://www.google.com/s2/favicons?domain=" + domain + "&sz=128",
      description: "Brand directory entry only. Univance is not affiliated with or endorsed by " + title + ". Product availability is not implied.",
      createdBy: uid, createdAt: FieldValue.serverTimestamp(), updatedAt: FieldValue.serverTimestamp()
    });
  });
  await batch.commit();
  await audit(uid, "seed_brand_directory", "brands", { count: brands.length });
  return { ok: true, seeded: brands.length };
});

export const removeManagedContent = onCall(async (request) => {
  const uid = requireAuth(request);
  await requireAdmin(uid, false, "content");
  const collectionName = cleanText(request.data?.collection, 40);
  const itemId = cleanText(request.data?.itemId, 128);
  if (!managedCollections.includes(collectionName as typeof managedCollections[number]) || !itemId) throw new HttpsError("invalid-argument", "Unsupported content target.");
  await db.collection(collectionName).doc(itemId).delete();
  await audit(uid, "remove_managed_content", itemId, { collection: collectionName });
  return { ok: true };
});
