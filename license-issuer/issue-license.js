#!/usr/bin/env node
// Offline lifetime license issuer. Keep private_key.pem offline and never commit it.
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');
function fail(message) { console.error(message); process.exit(1); }
const requestPath = process.argv[2];
const customer = process.argv.slice(3).join(' ').trim();
if (!requestPath) fail('Usage: node issue-license.js <device-request.json> [customer-name]');
const request = JSON.parse(fs.readFileSync(requestPath, 'utf8'));
if (request.productId !== 'ghasoor-ramz' || typeof request.deviceId !== 'string' || request.deviceId.length < 20) fail('Invalid device request file.');
const privateKey = fs.readFileSync(path.join(__dirname, 'private_key.pem'), 'utf8');
const payload = {
  productId: 'ghasoor-ramz', licenseType: 'lifetime', maxDevices: 1,
  deviceId: request.deviceId, licenseId: crypto.randomUUID(), issuedAt: Date.now(),
  ...(customer ? { customer } : {})
};
const payloadBytes = Buffer.from(JSON.stringify(payload), 'utf8');
const signer = crypto.createSign('RSA-SHA256');
signer.update(payloadBytes); signer.end();
const certificate = { payload: payloadBytes.toString('base64url'), signature: signer.sign(privateKey).toString('base64url') };
const output = path.join(path.dirname(requestPath), `GhasoorRamz-${payload.licenseId.slice(0, 8)}.grlicense`);
fs.writeFileSync(output, JSON.stringify(certificate, null, 2), { mode: 0o600 });
console.log(`License created: ${output}`);
