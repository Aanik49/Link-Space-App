// Run from the firebase/ folder:  npx firebase-tools emulators:exec --only firestore,storage --project demo-linkspace "npm --prefix rules-tests test"
import { test, before, after } from 'node:test';
import { readFileSync } from 'node:fs';
import { initializeTestEnvironment, assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import { doc, setDoc, getDoc, deleteDoc, serverTimestamp } from 'firebase/firestore';
import { ref, uploadBytes, getBytes } from 'firebase/storage';

let env;
before(async () => {
  env = await initializeTestEnvironment({
    projectId: 'demo-linkspace',
    firestore: { rules: readFileSync('../firestore.rules', 'utf8'), host: '127.0.0.1', port: 8080 },
    storage: { rules: readFileSync('../storage.rules', 'utf8'), host: '127.0.0.1', port: 9199 },
  });
});
after(async () => env.cleanup());

const item = (id, extra = {}) => ({
  id, schemaVersion: 1, title: 'A link', contentType: 'LINK', url: 'https://example.org', isFavorite: false,
  isArchived: false, collectionIds: [], tagIds: [], savedAt: 1, updatedAt: 2, deletedAt: null, serverUpdatedAt: serverTimestamp(), ...extra,
});
const alice = () => env.authenticatedContext('alice').firestore();
const bob = () => env.authenticatedContext('bob').firestore();
const anon = () => env.unauthenticatedContext().firestore();

test('owner can write and read an item', async () => {
  await assertSucceeds(setDoc(doc(alice(), 'users/alice/savedItems/i1'), item('i1')));
  await assertSucceeds(getDoc(doc(alice(), 'users/alice/savedItems/i1')));
});
test('another user cannot read or write', async () => {
  await assertFails(getDoc(doc(bob(), 'users/alice/savedItems/i1')));
  await assertFails(setDoc(doc(bob(), 'users/alice/savedItems/i2'), item('i2')));
  await assertFails(deleteDoc(doc(bob(), 'users/alice/savedItems/i1')));
});
test('signed-out users get nothing', async () => {
  await assertFails(getDoc(doc(anon(), 'users/alice/savedItems/i1')));
  await assertFails(setDoc(doc(anon(), 'users/alice/savedItems/i3'), item('i3')));
});
test('a client-chosen UID path outside your own is refused', async () => {
  await assertFails(setDoc(doc(bob(), 'users/alice/tags/t1'), { id: 't1', schemaVersion: 1, name: 'x', normalizedName: 'x', updatedAt: 1, deletedAt: null, serverUpdatedAt: serverTimestamp() }));
});
test('wrong types and oversize data are refused', async () => {
  await assertFails(setDoc(doc(alice(), 'users/alice/savedItems/b1'), item('b1', { title: 5 })));
  await assertFails(setDoc(doc(alice(), 'users/alice/savedItems/b2'), item('b2', { title: 'x'.repeat(2001) })));
  await assertFails(setDoc(doc(alice(), 'users/alice/savedItems/b3'), item('b3', { contentType: 'EVIL' })));
});
test('unknown fields are refused', async () => {
  await assertFails(setDoc(doc(alice(), 'users/alice/savedItems/b4'), item('b4', { admin: true })));
});
test('id must match the document id', async () => {
  await assertFails(setDoc(doc(alice(), 'users/alice/savedItems/b5'), item('other')));
});
test('serverUpdatedAt must be the server clock', async () => {
  await assertFails(setDoc(doc(alice(), 'users/alice/savedItems/b6'), item('b6', { serverUpdatedAt: new Date(0) })));
});
test('an attachment path outside the owner folder is refused', async () => {
  await assertFails(setDoc(doc(alice(), 'users/alice/savedItems/b7'), item('b7', { attachmentPath: 'users/bob/items/b7/attachment.pdf', attachmentName: 'a.pdf' })));
  await assertSucceeds(setDoc(doc(alice(), 'users/alice/savedItems/b8'), item('b8', { attachmentPath: 'users/alice/items/b8/attachment.pdf', attachmentName: 'a.pdf', mimeType: 'application/pdf', attachmentSize: 10 })));
});
test('a tombstone is accepted with only its own fields', async () => {
  await assertSucceeds(setDoc(doc(alice(), 'users/alice/savedItems/i1'), { id: 'i1', schemaVersion: 1, updatedAt: 9, deletedAt: 9, serverUpdatedAt: serverTimestamp() }));
});
test('nothing outside users/{uid} is reachable', async () => {
  await assertFails(setDoc(doc(alice(), 'public/x'), { a: 1 }));
  await assertFails(getDoc(doc(alice(), 'users/bob/profile/main')));
});

const st = (uid) => env.authenticatedContext(uid).storage();
test('storage: owner uploads a small pdf, others cannot read it', async () => {
  await assertSucceeds(uploadBytes(ref(st('alice'), 'users/alice/items/i1/attachment.pdf'), new Uint8Array([1, 2, 3]), { contentType: 'application/pdf' }));
  await assertSucceeds(getBytes(ref(st('alice'), 'users/alice/items/i1/attachment.pdf')));
  await assertFails(getBytes(ref(st('bob'), 'users/alice/items/i1/attachment.pdf')));
});
test('storage: wrong type, wrong name and other user paths are refused', async () => {
  await assertFails(uploadBytes(ref(st('alice'), 'users/alice/items/i1/attachment.exe'), new Uint8Array([1]), { contentType: 'application/x-msdownload' }));
  await assertFails(uploadBytes(ref(st('alice'), 'users/alice/items/i1/evil.pdf'), new Uint8Array([1]), { contentType: 'application/pdf' }));
  await assertFails(uploadBytes(ref(st('bob'), 'users/alice/items/i1/attachment.pdf'), new Uint8Array([1]), { contentType: 'application/pdf' }));
});
