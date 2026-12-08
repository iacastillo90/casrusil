import { generateKeyPairSync, createPublicKey } from 'node:crypto';
import { writeFileSync } from 'node:fs';
const [rut, td, d, h, out] = process.argv.slice(2);
const { privateKey, publicKey } = generateKeyPairSync('rsa', { modulusLength: 1024 });
const pkcs1 = privateKey.export({ type: 'pkcs1', format: 'pem' });
const spki = publicKey.export({ type: 'spki', format: 'pem' });
const jwk = publicKey.export({ format: 'jwk' });
const b64 = (u) => Buffer.from(u, 'base64url').toString('base64');
const xml = `<?xml version="1.0"?>
<AUTORIZACION>
<CAF version="1.0">
<DA>
<RE>${rut}</RE>
<RS>COMERCIAL ANDES SPA</RS>
<TD>${td}</TD>
<RNG><D>${d}</D><H>${h}</H></RNG>
<FA>2026-12-01</FA>
<RSAPK><M>${b64(jwk.n)}</M><E>${b64(jwk.e)}</E></RSAPK>
<IDK>100</IDK>
</DA>
<FRMA algoritmo="SHA1withRSA">${Buffer.alloc(64).toString('base64')}</FRMA>
</CAF>
<RSASK>${pkcs1}</RSASK>
<RSAPUBK>${spki}</RSAPUBK>
</AUTORIZACION>
`;
writeFileSync(out, xml);
