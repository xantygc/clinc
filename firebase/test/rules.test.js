import { after, before, beforeEach, test } from "node:test";
import { readFileSync } from "node:fs";
import { assertFails, assertSucceeds, initializeTestEnvironment } from "@firebase/rules-unit-testing";
import {
  collection, deleteDoc, deleteField, doc, getDoc, getDocs, query, serverTimestamp, setDoc, Timestamp,
  updateDoc, where,
} from "firebase/firestore";

let env;
before(async () => {
  env = await initializeTestEnvironment({
    projectId: "demo-clinc",
    firestore: { rules: readFileSync(new URL("../firestore.rules", import.meta.url), "utf8") },
  });
});
after(() => env.cleanup());

const as = (uid, verified = true) => env.authenticatedContext(uid, { email_verified: verified }).firestore();
const inDays = (days) => Timestamp.fromMillis(Date.now() + days * 86_400_000);

const member = (name, position) => ({ name, position, active: true, basisPoints: null });
const group = (changes = {}) => ({
  name: "Casa",
  maxMembers: 3,
  members: { ana: member("Ana", 0), luis: member("Luis", 1), marta: member("Marta", 2) },
  accounts: { uAna: "ana" },
  accountIds: ["uAna"],
  createdBy: "uAna",
  joinedWith: null,
  ...changes,
});
const shared = { accounts: { uAna: "ana", uLuis: "luis" }, accountIds: ["uAna", "uLuis"] };
const invite = (changes = {}) => ({
  groupId: "casa", groupName: "Casa", memberId: "luis", memberName: "Luis", inviterName: "Ana",
  expiresAt: inDays(7), ...changes,
});
const expense = (by, changes = {}) => ({
  description: "Pan", note: "", category: "OTHER", date: "2026-12-28",
  money: { totalCents: 1000, paidBy: { ana: 1000 }, splitMode: "EQUAL", splitInput: { ana: 1, luis: 1 }, shares: { ana: 500, luis: 500 } },
  createdBy: by, createdAt: Timestamp.fromMillis(1), deletedAt: null, updatedBy: by, updatedAt: serverTimestamp(),
  ...changes,
});
const settlement = (changes = {}) => ({
  from: "luis", to: "ana", amountCents: 500, date: "2026-12-28", registeredBy: "luis", status: "PENDING",
  resolvedBy: null, resolvedAt: null, rejectionReason: null, updatedAt: serverTimestamp(), ...changes,
});
const resolved = (by, status = "CONFIRMED") =>
  ({ status, resolvedBy: by, resolvedAt: Timestamp.now(), updatedAt: serverTimestamp() });

const seed = (path, data) =>
  env.withSecurityRulesDisabled((context) => setDoc(doc(context.firestore(), path), data));
const join = (uid, memberId, code, base = group()) => updateDoc(doc(as(uid), "groups/casa"), {
  accounts: { ...base.accounts, [uid]: memberId }, accountIds: [...base.accountIds, uid], joinedWith: code,
});

beforeEach(() => env.clearFirestore());

test("crear un grupo solo con la cuenta propia", async () => {
  await assertSucceeds(setDoc(doc(as("uAna"), "groups/casa"), group()));
  await assertFails(setDoc(doc(as("uAna"), "groups/b"), group(shared)));
  await assertFails(setDoc(doc(as("uAna"), "groups/c"), group({ createdBy: "uLuis" })));
  await assertFails(setDoc(doc(as("uAna"), "groups/d"), group({ accounts: { uAna: "nadie" } })));
  await assertFails(setDoc(doc(as("uAna", false), "groups/e"), group()));
});

test("solo los miembros leen el grupo y sus movimientos", async () => {
  await seed("groups/casa", group(shared));
  await seed("groups/casa/expenses/1", expense("ana"));
  await seed("groups/casa/settlements/1", settlement());
  for (const path of ["groups/casa", "groups/casa/expenses/1", "groups/casa/settlements/1"]) {
    await assertSucceeds(getDoc(doc(as("uLuis"), path)));
    await assertFails(getDoc(doc(as("uOtro"), path)));
    await assertFails(getDoc(doc(as("uLuis", false), path)));
    await assertFails(getDoc(doc(env.unauthenticatedContext().firestore(), path)));
  }
  const groups = (uid) => collection(as(uid), "groups");
  await assertSucceeds(getDocs(query(groups("uLuis"), where("accountIds", "array-contains", "uLuis"))));
  await assertFails(getDocs(query(groups("uOtro"), where("accountIds", "array-contains", "uLuis"))));
  await assertFails(getDocs(groups("uLuis")));
});

test("nadie entra en un grupo sin invitación, ni un miembro mete a otro", async () => {
  await seed("groups/casa", group());
  await assertFails(join("uLuis", "luis", null));
  await assertFails(join("uLuis", "luis", "NOEXISTE"));
  await assertFails(updateDoc(doc(as("uAna"), "groups/casa"), shared));
});

test("unirse con una invitación vigente, y solo como la persona invitada", async () => {
  await seed("groups/casa", group());
  await seed("invites/ABCDEFGH", invite());
  await assertFails(join("uLuis", "marta", "ABCDEFGH"));
  await assertFails(join("uLuis", "luis", "ABCDEFGH", group({ accounts: {}, accountIds: [] })));
  await assertFails(updateDoc(doc(as("uLuis"), "groups/casa"), { ...shared, joinedWith: "ABCDEFGH", name: "Mío" }));
  await assertSucceeds(join("uLuis", "luis", "ABCDEFGH"));
  await assertFails(join("uOtro", "luis", "ABCDEFGH", group(shared)));
});

test("una invitación caducada, de otro grupo o de quien ya no está no sirve", async () => {
  await seed("groups/casa", group({ members: { ...group().members, marta: { ...member("Marta", 2), active: false } } }));
  await seed("invites/CADUCADA", invite({ expiresAt: inDays(-1) }));
  await seed("invites/OTRACASA", invite({ groupId: "otra" }));
  await seed("invites/YANOESTA", invite({ memberId: "marta", memberName: "Marta" }));
  await assertFails(join("uLuis", "luis", "CADUCADA"));
  await assertFails(join("uLuis", "luis", "OTRACASA"));
  await assertFails(join("uLuis", "marta", "YANOESTA"));
});

test("un grupo completo no admite más cuentas", async () => {
  const full = group({ ...shared, maxMembers: 2 });
  await seed("groups/casa", full);
  await seed("invites/ABCDEFGH", invite({ memberId: "marta", memberName: "Marta" }));
  await assertFails(join("uMarta", "marta", "ABCDEFGH", full));
});

test("solo un miembro invita, a alguien del grupo sin cuenta y por pocos días", async () => {
  await seed("groups/casa", group(shared));
  const marta = { memberId: "marta", memberName: "Marta" };
  await assertSucceeds(setDoc(doc(as("uAna"), "invites/ABCDEFGH"), invite(marta)));
  await assertFails(setDoc(doc(as("uAna"), "invites/ABCDEFG2"), invite()));
  await assertFails(setDoc(doc(as("uAna"), "invites/ABCDEFG3"), invite({ ...marta, expiresAt: inDays(30) })));
  await assertFails(setDoc(doc(as("uAna"), "invites/ABCDEFG4"), invite({ ...marta, inviterName: "Luis" })));
  await assertFails(setDoc(doc(as("uAna"), "invites/corto"), invite(marta)));
  await assertFails(setDoc(doc(as("uOtro"), "invites/ABCDEFG5"), invite(marta)));
});

test("las invitaciones se leen de una en una, con el código", async () => {
  await seed("groups/casa", group());
  await seed("invites/ABCDEFGH", invite());
  await assertSucceeds(getDoc(doc(as("uLuis"), "invites/ABCDEFGH")));
  await assertFails(getDocs(collection(as("uLuis"), "invites")));
  await assertFails(deleteDoc(doc(as("uLuis"), "invites/ABCDEFGH")));
  await assertSucceeds(deleteDoc(doc(as("uAna"), "invites/ABCDEFGH")));
});

test("editar el grupo, salir y quitar a otros", async () => {
  await seed("groups/casa", group(shared));
  await assertSucceeds(updateDoc(doc(as("uLuis"), "groups/casa"), { name: "Piso", "members.nora": member("Nora", 3) }));
  await assertFails(updateDoc(doc(as("uLuis"), "groups/casa"), { createdBy: "uLuis" }));
  await assertFails(updateDoc(doc(as("uLuis"), "groups/casa"), { "accounts.uLuis": "ana" }));
  await assertFails(updateDoc(doc(as("uLuis"), "groups/casa"), { accounts: { uLuis: "luis" }, accountIds: ["uLuis"] }));
  await assertFails(updateDoc(doc(as("uOtro"), "groups/casa"), { name: "Mío" }));
  await assertFails(deleteDoc(doc(as("uAna"), "groups/casa")));

  const withoutLuis = { "accounts.uLuis": deleteField(), accountIds: ["uAna"], "members.luis.active": false };
  await assertSucceeds(updateDoc(doc(as("uAna"), "groups/casa"), withoutLuis));
  await assertFails(getDoc(doc(as("uLuis"), "groups/casa")));

  await seed("groups/casa", group(shared));
  await assertSucceeds(updateDoc(doc(as("uLuis"), "groups/casa"), withoutLuis));
});

test("los gastos los apunta uno mismo y los corrige cualquier miembro", async () => {
  await seed("groups/casa", group(shared));
  const path = "groups/casa/expenses/1";
  await assertFails(setDoc(doc(as("uAna"), path), expense("luis")));
  await assertFails(setDoc(doc(as("uOtro"), path), expense("ana")));
  await assertSucceeds(setDoc(doc(as("uAna"), path), expense("ana")));
  await assertSucceeds(setDoc(doc(as("uLuis"), path), expense("ana", { description: "Leche", updatedBy: "luis" })));
  await assertFails(setDoc(doc(as("uLuis"), path), expense("ana", { updatedBy: "ana" })));
  await assertFails(setDoc(doc(as("uLuis"), path), expense("luis")));
  await assertFails(deleteDoc(doc(as("uAna"), path)));
});

test("un grupo solo se borra, con sus movimientos, cuando queda una única cuenta", async () => {
  await seed("groups/casa", group(shared));
  await seed("groups/casa/expenses/1", expense("ana"));
  await seed("groups/casa/settlements/1", settlement());
  await seed("groups/casa/changes/1", { expenseId: "1", by: "ana", at: Timestamp.now(), action: "CREATED", fields: [], updatedAt: Timestamp.now() });
  const paths = ["groups/casa/expenses/1", "groups/casa/settlements/1", "groups/casa/changes/1", "groups/casa"];
  for (const path of paths) await assertFails(deleteDoc(doc(as("uAna"), path)));

  await seed("groups/casa", group());
  for (const path of paths) await assertFails(deleteDoc(doc(as("uOtro"), path)));
  for (const path of paths) await assertSucceeds(deleteDoc(doc(as("uAna"), path)));
});

test("un gasto con datos imposibles se rechaza", async () => {
  await seed("groups/casa", group(shared));
  const money = expense("ana").money;
  const invalid = [
    { money: { ...money, totalCents: 0 } }, { money: { ...money, totalCents: 10.5 } }, { date: "ayer" },
    { updatedAt: Timestamp.fromMillis(1) }, { extra: 1 }, { note: "x".repeat(5001) },
  ];
  for (const changes of invalid) {
    await assertFails(setDoc(doc(as("uAna"), "groups/casa/expenses/1"), expense("ana", changes)));
  }
});

test("un pago nace pendiente y registrado por quien participa en él", async () => {
  await seed("groups/casa", group(shared));
  const path = "groups/casa/settlements/1";
  await assertFails(setDoc(doc(as("uLuis"), path), settlement(resolved("ana"))));
  await assertFails(setDoc(doc(as("uAna"), path), settlement()));
  await assertFails(setDoc(doc(as("uLuis"), path), settlement({ from: "ana", to: "marta" })));
  await assertSucceeds(setDoc(doc(as("uLuis"), path), settlement()));
});

test("solo la otra parte confirma o rechaza un pago, y una sola vez", async () => {
  await seed("groups/casa", group({
    accounts: { ...shared.accounts, uMarta: "marta" }, accountIds: [...shared.accountIds, "uMarta"],
  }));
  await seed("groups/casa/settlements/1", settlement());
  const pay = (uid) => doc(as(uid), "groups/casa/settlements/1");
  await assertFails(updateDoc(pay("uLuis"), resolved("luis")));
  await assertFails(updateDoc(pay("uLuis"), resolved("ana")));
  await assertFails(updateDoc(pay("uMarta"), resolved("marta")));
  await assertFails(updateDoc(pay("uMarta"), resolved("ana")));
  await assertFails(updateDoc(pay("uAna"), { ...resolved("ana"), amountCents: 1 }));
  await assertSucceeds(updateDoc(pay("uAna"), resolved("ana")));
  await assertFails(updateDoc(pay("uAna"), { ...resolved("ana", "REJECTED"), rejectionReason: "No" }));
  await assertFails(deleteDoc(pay("uAna")));
});

test("lo que ya había en el móvil solo se sube antes de que entre nadie más", async () => {
  await seed("groups/casa", group());
  await assertSucceeds(setDoc(doc(as("uAna"), "groups/casa/expenses/1"), expense("luis", { updatedBy: "ana" })));
  await assertSucceeds(setDoc(doc(as("uAna"), "groups/casa/settlements/1"), settlement(resolved("ana"))));
  await assertFails(setDoc(doc(as("uAna"), "groups/casa/settlements/2"), settlement(resolved("luis"))));
  await seed("groups/casa", group(shared));
  await assertFails(setDoc(doc(as("uAna"), "groups/casa/expenses/2"), expense("luis", { updatedBy: "ana" })));
  await assertFails(setDoc(doc(as("uAna"), "groups/casa/settlements/3"), settlement(resolved("ana"))));
});

test("el historial solo se añade, y cada cual firma lo suyo", async () => {
  await seed("groups/casa", group(shared));
  const change = (by) => ({
    expenseId: "1", by, at: Timestamp.now(), action: "EDITED",
    fields: [{ field: "AMOUNT", before: "1000", after: "1200" }], updatedAt: serverTimestamp(),
  });
  const path = "groups/casa/changes/1";
  await assertFails(setDoc(doc(as("uLuis"), path), change("ana")));
  await assertFails(setDoc(doc(as("uOtro"), path), change("ana")));
  await assertSucceeds(setDoc(doc(as("uLuis"), path), change("luis")));
  await assertSucceeds(getDoc(doc(as("uAna"), path)));
  await assertFails(getDoc(doc(as("uOtro"), path)));
  await assertFails(updateDoc(doc(as("uLuis"), path), { action: "CREATED" }));
  await assertFails(deleteDoc(doc(as("uLuis"), path)));
});
