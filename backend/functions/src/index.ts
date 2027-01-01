import { initializeApp } from "firebase-admin/app";
import { getFirestore, FieldValue } from "firebase-admin/firestore";
import { defineString } from "firebase-functions/params";
import { HttpsError, onCall } from "firebase-functions/v2/https";

initializeApp();
const db = getFirestore();
const superAdminUid = defineString("UNIVANCE_SUPER_ADMIN_UID");

function requireAuth(request: { auth?: { uid: string; token: Record<string, unknown> } | null }): string {
  if (!request.auth?.uid) throw new HttpsError("unauthenticated", "Please sign in first.");
  return request.auth.uid;
}
async function requireAdmin(uid: string, superOnly = false): Promise<void> {
  const snap = await db.collection("admins").doc(uid).get();
  if (!snap.exists) throw new HttpsError("permission-denied", "Administrator access required.");
  if (superOnly && snap.get("role") !== "super_admin") {
    throw new HttpsError("permission-denied", "Super Admin access required.");
  }
}
function cleanText(value: unknown, max: number): string {
  if (typeof value !== "string") return "";
  return value.trim().replace(/[\u0000-\u0008\u000B\u000C\u000E-\u001F]/g, "").slice(0, max);
}

export const bootstrapSuperAdmin = onCall(async (request) => {
  const uid = requireAuth(request);
  if (!superAdminUid.value() || uid !== superAdminUid.value()) {
    throw new HttpsError("permission-denied", "This account is not authorized for initial setup.");
  }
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
    ? request.data.permissions.filter((p: unknown) => typeof p === "string").slice(0, 30)
    : [];
  if (!targetUid || targetUid === actorUid || !["admin", "support", "content", "ticketing"].includes(role)) {
    throw new HttpsError("invalid-argument", "A valid target UID and restricted admin role are required.");
  }
  await db.collection("admins").doc(targetUid).set({
    role, permissions, active: true, updatedAt: FieldValue.serverTimestamp(), updatedBy: actorUid
  });
  await db.collection("auditLogs").add({ actorUid, action: "set_admin", targetUid, role, permissions, createdAt: FieldValue.serverTimestamp() });
  return { ok: true };
});

export const submitTicketRequest = onCall(async (request) => {
  const uid = requireAuth(request);
  const user = await db.collection("users").doc(uid).get();
  if (user.get("entitlements.upgraded") !== true) {
    throw new HttpsError("failed-precondition", "Ticket requests require an upgraded account.");
  }
  const departureCity = cleanText(request.data?.departureCity, 100);
  const destinationCity = cleanText(request.data?.destinationCity, 100);
  const travelDate = cleanText(request.data?.travelDate, 20);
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
  await ref.set({
    ownerUid: uid, reference: "UNI-" + ref.id.slice(0, 8).toUpperCase(),
    departureCity, destinationCity, travelDate, passengers, pickupRequired,
    ...(pickupRequired ? { pickupAddress } : {}), contact, notes,
    status: "submitted", createdAt: FieldValue.serverTimestamp(), updatedAt: FieldValue.serverTimestamp()
  });
  return { ticketId: ref.id, reference: "UNI-" + ref.id.slice(0, 8).toUpperCase(), status: "submitted" };
});

export const createSupportRequest = onCall(async (request) => {
  const uid = requireAuth(request);
  const subject = cleanText(request.data?.subject, 140);
  const category = cleanText(request.data?.category, 60);
  const description = cleanText(request.data?.description, 4000);
  if (!subject || !category || description.length < 10) {
    throw new HttpsError("invalid-argument", "Subject, category and a detailed description are required.");
  }
  const ref = db.collection("supportTickets").doc();
  await ref.set({
    ownerUid: uid, reference: "SUP-" + ref.id.slice(0, 8).toUpperCase(),
    subject, category, status: "open", createdAt: FieldValue.serverTimestamp(), updatedAt: FieldValue.serverTimestamp()
  });
  await ref.collection("messages").add({
    senderUid: uid, body: description, createdAt: FieldValue.serverTimestamp()
  });
  return { ticketId: ref.id, reference: "SUP-" + ref.id.slice(0, 8).toUpperCase(), status: "open" };
});

export const setTicketStatus = onCall(async (request) => {
  const uid = requireAuth(request);
  await requireAdmin(uid);
  const ticketId = cleanText(request.data?.ticketId, 128);
  const status = request.data?.status;
  if (!ticketId || !["under_review", "approved", "rejected", "completed"].includes(status)) {
    throw new HttpsError("invalid-argument", "Invalid ticket or status.");
  }
  const ref = db.collection("tickets").doc(ticketId);
  await db.runTransaction(async (tx) => {
    const ticket = await tx.get(ref);
    if (!ticket.exists) throw new HttpsError("not-found", "Ticket request not found.");
    tx.update(ref, { status, updatedAt: FieldValue.serverTimestamp(), reviewedBy: uid });
    tx.set(db.collection("auditLogs").doc(), { actorUid: uid, action: "ticket_status_changed", targetId: ticketId, previousStatus: ticket.get("status"), status, createdAt: FieldValue.serverTimestamp() });
    tx.set(db.collection("notifications").doc(), { ownerUid: ticket.get("ownerUid"), type: "ticket_status", title: "Ticket request updated", body: "Your request status is now " + status.replace("_", " ") + ".", read: false, createdAt: FieldValue.serverTimestamp() });
  });
  return { ok: true };
});

export const publishAnnouncement = onCall(async (request) => {
  const uid = requireAuth(request);
  await requireAdmin(uid);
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
