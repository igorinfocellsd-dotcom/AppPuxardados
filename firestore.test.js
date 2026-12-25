const test = require('node:test');
const fs = require('node:fs');
const {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails,
} = require('@firebase/rules-unit-testing');

const PROJECT_ID = 'streampulse-test-rules';
const DB_ID = 'ai-studio-android-streampu-5482c341-2f20-4f70-baa7-042c792372af';

let testEnv;

function validSourcePayload(userId, overrides = {}) {
  const now = new Date(Date.now() - 5000);
  return {
    userId,
    name: 'Brasil Aberto Cloud',
    code: 'SRC-BR01',
    country: 'BR',
    category: 'all',
    status: 'ACTIVE',
    channelCount: 2,
    openStreamCount: 1,
    catalogMetaCount: 1,
    description: 'Fonte em nuvem criada via varredura geral.',
    includeClosedMeta: true,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validChannelPayload(userId, sourceId, overrides = {}) {
  const now = new Date(Date.now() - 5000);
  return {
    userId,
    sourceId,
    name: 'TV Brasil Demo',
    code: 'RST-TVB1',
    streamUrl: 'https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8',
    category: 'general',
    country: 'BR',
    tvgId: 'TVBrasil.br',
    logoUrl: 'https://example.com/logo.png',
    network: 'EBC',
    website: 'https://tvbrasil.ebc.com.br',
    quality: '1080p',
    status: 'ONLINE',
    hasStream: true,
    latencyMs: 120,
    httpCode: 200,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

test.before(async () => {
  const rules = fs.readFileSync('firestore.rules', 'utf8');
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: '127.0.0.1',
      port: 8085,
      databaseId: DB_ID,
    },
  });
});

test.after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

test.beforeEach(async () => {
  await testEnv.clearFirestore();
});

test('owner can create, read, list, update status/name/counts, and delete a CloudSource', async () => {
  const alice = testEnv.authenticatedContext('alice').firestore(DB_ID);
  const srcRef = alice.collection('users').doc('alice').collection('cloud_sources').doc('src_1');

  await assertSucceeds(srcRef.set(validSourcePayload('alice')));
  await assertSucceeds(srcRef.get());
  await assertSucceeds(alice.collection('users').doc('alice').collection('cloud_sources').get());

  await assertSucceeds(srcRef.update({
    name: 'Brasil Notícias VIP',
    status: 'PAUSED',
    channelCount: 5,
    openStreamCount: 4,
    catalogMetaCount: 1,
    updatedAt: new Date(Date.now() - 2000),
  }));

  await assertSucceeds(srcRef.delete());
});

test('owner can create open-stream and closed-metadata channels in a CloudSource', async () => {
  const alice = testEnv.authenticatedContext('alice').firestore(DB_ID);
  const srcRef = alice.collection('users').doc('alice').collection('cloud_sources').doc('src_1');
  await assertSucceeds(srcRef.set(validSourcePayload('alice')));

  const openRef = srcRef.collection('channels').doc('ch_open_1');
  await assertSucceeds(openRef.set(validChannelPayload('alice', 'src_1')));

  const closedRef = srcRef.collection('channels').doc('ch_meta_1');
  await assertSucceeds(
    closedRef.set(
      validChannelPayload('alice', 'src_1', {
        name: 'Canal Fechado Exemplo',
        code: 'RST-FECH',
        streamUrl: '',
        status: 'CATALOG',
        hasStream: false,
        latencyMs: 0,
        httpCode: 0,
      })
    )
  );

  await assertSucceeds(srcRef.collection('channels').get());
  await assertSucceeds(openRef.update({
    status: 'OFFLINE',
    latencyMs: 500,
    httpCode: 404,
    updatedAt: new Date(Date.now() - 1000),
  }));
  await assertSucceeds(closedRef.delete());
});

test('unauthenticated user is denied read and write everywhere', async () => {
  const anon = testEnv.unauthenticatedContext().firestore(DB_ID);
  const srcRef = anon.collection('users').doc('alice').collection('cloud_sources').doc('src_1');
  await assertFails(srcRef.set(validSourcePayload('alice')));
  await assertFails(srcRef.get());
  await assertFails(anon.collection('users').doc('alice').collection('cloud_sources').get());
});

test('cross-user access is strictly denied', async () => {
  const alice = testEnv.authenticatedContext('alice').firestore(DB_ID);
  const bob = testEnv.authenticatedContext('bob').firestore(DB_ID);

  await assertSucceeds(
    alice.collection('users').doc('alice').collection('cloud_sources').doc('src_1')
      .set(validSourcePayload('alice'))
  );

  await assertFails(
    bob.collection('users').doc('alice').collection('cloud_sources').doc('src_1').get()
  );
  await assertFails(
    bob.collection('users').doc('alice').collection('cloud_sources').get()
  );
  await assertFails(
    bob.collection('users').doc('alice').collection('cloud_sources').doc('src_1')
      .update({ status: 'PAUSED', updatedAt: new Date(Date.now() - 1000) })
  );
  await assertFails(
    bob.collection('users').doc('alice').collection('cloud_sources').doc('src_1')
      .collection('channels').doc('ch_1')
      .set(validChannelPayload('bob', 'src_1'))
  );
});

test('rejects invalid status, ghost fields, oversized fields, future timestamp, and immutable field mutation', async () => {
  const alice = testEnv.authenticatedContext('alice').firestore(DB_ID);
  const col = alice.collection('users').doc('alice').collection('cloud_sources');

  await assertFails(col.doc('bad_status').set(validSourcePayload('alice', { status: 'DELETED' })));
  await assertFails(col.doc('ghost').set(validSourcePayload('alice', { extraAdminFlag: true })));
  await assertFails(col.doc('huge_name').set(validSourcePayload('alice', { name: 'A'.repeat(120) })));
  await assertFails(col.doc('future_ts').set(validSourcePayload('alice', { createdAt: new Date(Date.now() + 86400000) })));
  await assertFails(col.doc('bad_id!').set(validSourcePayload('alice')));

  await assertSucceeds(col.doc('src_ok').set(validSourcePayload('alice')));
  await assertFails(col.doc('src_ok').update({ userId: 'mallory', updatedAt: new Date(Date.now() - 1000) }));
  await assertFails(col.doc('src_ok').update({ createdAt: new Date(Date.now() - 999999), updatedAt: new Date(Date.now() - 1000) }));
});

test('rejects channel with hasStream=true and invalid URL or mismatched sourceId', async () => {
  const alice = testEnv.authenticatedContext('alice').firestore(DB_ID);
  const srcRef = alice.collection('users').doc('alice').collection('cloud_sources').doc('src_1');
  await assertSucceeds(srcRef.set(validSourcePayload('alice')));

  await assertFails(
    srcRef.collection('channels').doc('bad_url')
      .set(validChannelPayload('alice', 'src_1', { hasStream: true, streamUrl: 'ftp://invalid' }))
  );
  await assertFails(
    srcRef.collection('channels').doc('meta_with_url')
      .set(validChannelPayload('alice', 'src_1', { hasStream: false, streamUrl: 'https://example.com/a.m3u8' }))
  );
  await assertFails(
    srcRef.collection('channels').doc('wrong_source')
      .set(validChannelPayload('alice', 'src_OTHER'))
  );
});
