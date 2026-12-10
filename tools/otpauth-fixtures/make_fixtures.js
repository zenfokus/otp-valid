#!/usr/bin/env node
// Generates OTP Auth (iOS) test files with made-up accounts for the importer tests.
//
// File format as documented by the MIT-licensed reference decrypter
// https://github.com/CooperRS/decrypt-otpauth-files (Copyright (c) 2017 Roland Moers).
// This script is an independent implementation of the writer side: it builds
// NSKeyedArchiver binary property lists and encrypts them the same way OTP Auth does.
//
// Usage: node tools/otpauth-fixtures/make_fixtures.js <output dir>
// All accounts are invented; the password of every file is "test".

'use strict';

const crypto = require('crypto');
const fs = require('fs');
const path = require('path');

const PASSWORD = 'test';

// --- binary property list writer ------------------------------------------------

class Uid { constructor(value) { this.value = value; } }
class Real { constructor(value) { this.value = value; } }

function writeBplist(root) {
    const objects = [];
    const encodeObject = (value) => {
        const index = objects.length;
        objects.push(null);
        objects[index] = serialize(value);
        return index;
    };

    const lengthHeader = (marker, length) => {
        if (length < 15) {
            return Buffer.from([marker | length]);
        }
        return Buffer.concat([Buffer.from([marker | 0x0f]), intBytes(length)]);
    };

    const intBytes = (n) => {
        if (n < 0 || n > 0xffffffff) {
            const b = Buffer.alloc(9); b[0] = 0x13; b.writeBigInt64BE(BigInt(n), 1); return b;
        }
        if (n <= 0xff) return Buffer.from([0x10, n]);
        if (n <= 0xffff) { const b = Buffer.alloc(3); b[0] = 0x11; b.writeUInt16BE(n, 1); return b; }
        const b = Buffer.alloc(5); b[0] = 0x12; b.writeUInt32BE(n, 1); return b;
    };

    const serialize = (value) => {
        if (value === false) return Buffer.from([0x08]);
        if (value === true) return Buffer.from([0x09]);
        if (value instanceof Uid) {
            if (value.value <= 0xff) return Buffer.from([0x80, value.value]);
            const b = Buffer.alloc(3); b[0] = 0x81; b.writeUInt16BE(value.value, 1); return b;
        }
        if (value instanceof Real) {
            const b = Buffer.alloc(9); b[0] = 0x23; b.writeDoubleBE(value.value, 1); return b;
        }
        if (typeof value === 'number') return intBytes(value);
        if (Buffer.isBuffer(value)) return Buffer.concat([lengthHeader(0x40, value.length), value]);
        if (typeof value === 'string') {
            if (/^[\x00-\x7f]*$/.test(value)) {
                return Buffer.concat([lengthHeader(0x50, value.length), Buffer.from(value, 'ascii')]);
            }
            const le = Buffer.from(value, 'utf16le');
            const be = Buffer.alloc(le.length);
            for (let i = 0; i < le.length; i += 2) { be[i] = le[i + 1]; be[i + 1] = le[i]; }
            return Buffer.concat([lengthHeader(0x60, be.length / 2), be]);
        }
        if (Array.isArray(value)) {
            const idx = value.map(encodeObject);
            return Buffer.concat([lengthHeader(0xa0, idx.length), refBytes(idx)]);
        }
        if (typeof value === 'object') {
            const keys = Object.keys(value);
            const keyIdx = keys.map(encodeObject);
            const valIdx = keys.map((k) => encodeObject(value[k]));
            return Buffer.concat([lengthHeader(0xd0, keys.length), refBytes(keyIdx), refBytes(valIdx)]);
        }
        throw new Error('unsupported value: ' + value);
    };
    const refBytes = (idx) => {
        const b = Buffer.alloc(idx.length * 2);
        idx.forEach((v, i) => b.writeUInt16BE(v, i * 2));
        return b;
    };

    const top = encodeObject(root);
    const header = Buffer.from('bplist00', 'ascii');
    const offsets = [];
    let pos = header.length;
    for (const obj of objects) { offsets.push(pos); pos += obj.length; }
    const offsetTable = Buffer.alloc(offsets.length * 4);
    offsets.forEach((o, i) => offsetTable.writeUInt32BE(o, i * 4));
    const trailer = Buffer.alloc(32);
    trailer[6] = 4; // offset int size
    trailer[7] = 2; // object ref size
    trailer.writeBigUInt64BE(BigInt(objects.length), 8);
    trailer.writeBigUInt64BE(BigInt(top), 16);
    trailer.writeBigUInt64BE(BigInt(pos), 24);
    return Buffer.concat([header, ...objects, offsetTable, trailer]);
}

// --- NSKeyedArchiver ------------------------------------------------------------

// Markers for values that need an Objective-C class.
const mutableString = (s) => ({ __kind: 'NSMutableString', value: s });
const mutableData = (b) => ({ __kind: 'NSMutableData', value: b });
const date = (secondsSince2001) => ({ __kind: 'NSDate', value: secondsSince2001 });
const real = (n) => ({ __kind: 'real', value: n });
const object = (className, fields) => ({ __kind: 'object', className, fields });

function keyedArchive(rootValue) {
    const objs = ['$null'];
    const classes = {};
    const classUid = (name, chain) => {
        if (!classes[name]) {
            objs.push({ $classname: name, $classes: chain });
            classes[name] = new Uid(objs.length - 1);
        }
        return classes[name];
    };
    const push = (value) => { objs.push(value); return new Uid(objs.length - 1); };
    const reserve = () => { objs.push(null); return objs.length - 1; };

    // Returns a UID reference to the archived value.
    const ref = (value) => {
        if (value === null || value === undefined) return new Uid(0);
        if (typeof value === 'string') return push(value);
        if (Buffer.isBuffer(value)) return push(value);
        if (typeof value === 'number') return push(value);
        if (Array.isArray(value)) {
            const i = reserve();
            objs[i] = { 'NS.objects': value.map(ref), $class: classUid('NSArray', ['NSArray', 'NSObject']) };
            return new Uid(i);
        }
        switch (value.__kind) {
            case 'real': return push(new Real(value.value));
            case 'NSMutableString': {
                const i = reserve();
                objs[i] = { 'NS.string': value.value, $class: classUid('NSMutableString', ['NSMutableString', 'NSString', 'NSObject']) };
                return new Uid(i);
            }
            case 'NSMutableData': {
                const i = reserve();
                objs[i] = { 'NS.data': value.value, $class: classUid('NSMutableData', ['NSMutableData', 'NSData', 'NSObject']) };
                return new Uid(i);
            }
            case 'NSDate': {
                const i = reserve();
                objs[i] = { 'NS.time': new Real(value.value), $class: classUid('NSDate', ['NSDate', 'NSObject']) };
                return new Uid(i);
            }
            case 'object': {
                const i = reserve();
                const out = {};
                for (const [k, v] of Object.entries(value.fields)) {
                    // encodeInteger:forKey: stores integers inline, everything else by reference
                    out[k] = typeof v === 'number' ? v : ref(v);
                }
                out.$class = classUid(value.className, [value.className, 'NSObject']);
                objs[i] = out;
                return new Uid(i);
            }
            default: {
                const i = reserve();
                const keys = Object.keys(value);
                objs[i] = {
                    'NS.keys': keys.map((k) => push(k)),
                    'NS.objects': keys.map((k) => ref(value[k])),
                    $class: classUid('NSDictionary', ['NSDictionary', 'NSObject']),
                };
                return new Uid(i);
            }
        }
    };

    const root = ref(rootValue);
    return writeBplist({
        $version: 100000,
        $archiver: 'NSKeyedArchiver',
        $top: { root },
        $objects: objs,
    });
}

// --- crypto ---------------------------------------------------------------------

const sha256 = (b) => crypto.createHash('sha256').update(b).digest();
const sha1 = (b) => crypto.createHash('sha1').update(b).digest();

function aesCbc(key, iv, data) {
    const cipher = crypto.createCipheriv('aes-256-cbc', key, iv);
    return Buffer.concat([cipher.update(data), cipher.final()]);
}

function rncryptor(password, plaintext) {
    const encSalt = crypto.randomBytes(8);
    const hmacSalt = crypto.randomBytes(8);
    const iv = crypto.randomBytes(16);
    const encKey = crypto.pbkdf2Sync(Buffer.from(password, 'utf8'), encSalt, 10000, 32, 'sha1');
    const hmacKey = crypto.pbkdf2Sync(Buffer.from(password, 'utf8'), hmacSalt, 10000, 32, 'sha1');
    const ciphertext = aesCbc(encKey, iv, plaintext);
    const message = Buffer.concat([Buffer.from([3, 1]), encSalt, hmacSalt, iv, ciphertext]);
    const hmac = crypto.createHmac('sha256', hmacKey).update(message).digest();
    return Buffer.concat([message, hmac]);
}

const outerBackup = (plist) => aesCbc(sha256(Buffer.from('Authenticator')), Buffer.alloc(16), plist);
const outerAccount = (plist) => aesCbc(sha256(Buffer.from('OTPAuth')), Buffer.alloc(16), plist);

// --- test data ------------------------------------------------------------------

const TYPE = { HOTP: 1, TOTP: 2 };
const ALGO = { SHA1: 1, SHA256: 2, SHA512: 3, MD5: 4 };

const secret = (ascii) => Buffer.from(ascii, 'ascii');

function account(fields) {
    return object('ACOTPAccount', {
        label: fields.label,
        issuer: fields.issuer,
        secret: fields.secret,
        type: fields.type,
        algorithm: fields.algorithm,
        digits: fields.digits,
        counter: fields.counter || 0,
        period: fields.period || 30,
        refDate: date(0),
    });
}

const ACCOUNTS = {
    acme: { label: 'alex@example.com', issuer: 'Acme Cloud', secret: secret('12345678901234567890'), type: TYPE.TOTP, algorithm: ALGO.SHA1, digits: 6, period: 30 },
    northwind: { label: 'team@example.org', issuer: mutableString('Northwind'), secret: secret('12345678901234567890123456789012'), type: TYPE.TOTP, algorithm: ALGO.SHA256, digits: 8, period: 60 },
    contoso: { label: 'alex', issuer: 'Contoso Mail', secret: secret('1234567890123456789012345678901234567890123456789012345678901234'), type: TYPE.HOTP, algorithm: ALGO.SHA512, digits: 6, counter: 5 },
    noIssuer: { label: mutableString('Fabrikam VPN'), issuer: null, secret: secret('abcdefghijklmnopqrst'), type: TYPE.TOTP, algorithm: ALGO.SHA1, digits: 6, period: 30 },
    legacy: { label: 'old@example.net', issuer: 'Legacy Portal', secret: secret('legacylegacylegacy00'), type: TYPE.TOTP, algorithm: ALGO.MD5, digits: 6, period: 30 },
};

function backupArchive() {
    return keyedArchive({
        Folders: [
            object('ACOTPFolder', { name: 'Work', accounts: [account(ACCOUNTS.acme), account(ACCOUNTS.northwind)] }),
            object('ACOTPFolder', { name: mutableString('Personal'), accounts: [account(ACCOUNTS.contoso), account(ACCOUNTS.legacy)] }),
            object('ACOTPFolder', { name: 'Accounts', accounts: [account(ACCOUNTS.noIssuer)] }),
            object('ACOTPFolder', { name: 'Empty', accounts: [] }),
        ],
    });
}

function backupV11(inner) {
    return outerBackup(keyedArchive({ Version: real(1.1), WrappedData: mutableData(rncryptor(PASSWORD, inner)) }));
}

function backupV10(inner) {
    const ivString = 'B5A3C7E1-0000-4000-8000-00000000ABCD';
    const salt = 'otp-valid-test-salt';
    const key = sha256(Buffer.from(salt + '-' + PASSWORD, 'utf8'));
    const iv = sha1(Buffer.from(ivString, 'utf8')).subarray(0, 16);
    return outerBackup(keyedArchive({ Version: real(1.0), IV: ivString, Salt: salt, WrappedData: mutableData(aesCbc(key, iv, inner)) }));
}

function accountDict(a) {
    return {
        label: a.label, issuer: a.issuer, secret: a.secret, type: a.type, algorithm: a.algorithm,
        digits: a.digits, counter: a.counter || 0, period: a.period || 30,
    };
}

function accountV12() {
    const inner = keyedArchive(accountDict(ACCOUNTS.acme));
    return outerAccount(keyedArchive({ Version: real(1.2), Data: mutableData(rncryptor(PASSWORD, inner)) }));
}

function accountV11() {
    const ivBytes = Buffer.from('otp-valid-account-iv', 'ascii');
    const salt = 'otp-valid-account-salt';
    const key = sha256(Buffer.from(salt + '-' + PASSWORD, 'utf8'));
    const iv = sha1(ivBytes).subarray(0, 16);
    const inner = keyedArchive(accountDict(ACCOUNTS.contoso));
    return outerAccount(keyedArchive({ Version: real(1.1), IV: ivBytes, Salt: salt, Data: mutableData(aesCbc(key, iv, inner)) }));
}

function tampered(inner) {
    const wrapped = rncryptor(PASSWORD, inner);
    wrapped[40] ^= 0x01; // flip a ciphertext bit, the HMAC no longer matches
    return outerBackup(keyedArchive({ Version: real(1.1), WrappedData: mutableData(wrapped) }));
}

function main() {
    const out = process.argv[2];
    if (!out) {
        console.error('usage: make_fixtures.js <output dir>');
        process.exit(1);
    }
    fs.mkdirSync(out, { recursive: true });
    const inner = backupArchive();
    const files = {
        'otpauth_backup_v11.otpauthdb': backupV11(inner),
        'otpauth_backup_v10.otpauthdb': backupV10(inner),
        'otpauth_backup_tampered.otpauthdb': tampered(inner),
        'otpauth_account_v12.otpauth': accountV12(),
        'otpauth_account_v11.otpauth': accountV11(),
    };
    for (const [name, data] of Object.entries(files)) {
        fs.writeFileSync(path.join(out, name), data);
        console.log(name, data.length);
    }
}

main();
