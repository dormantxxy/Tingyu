// 备用音源沙箱 prelude：给 .jdr 源脚本提供它需要的全局 API。
// 所有宿主能力都通过 globalThis.__xxx 桥到 Kotlin 侧，跨边界只用字符串。
'use strict';
(() => {
  let registered = null;

  globalThis.registerSource = (source) => {
    if (!source || typeof source !== 'object' || Array.isArray(source)) {
      throw new Error('registerSource(源对象) 需要一个对象参数');
    }
    if (typeof source.id !== 'string' || !source.id) {
      throw new Error('registerSource 缺少 id 字符串');
    }
    registered = source;
  };

  const host = (name) => {
    const fn = globalThis[name];
    if (typeof fn !== 'function') throw new Error('宿主缺少 ' + name);
    return fn;
  };

  // ---------- 字节工具（纯 JS） ----------
  const B64_CHARS = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/';

  const utf8ToBytes = (str) => {
    str = String(str);
    const out = [];
    for (let i = 0; i < str.length; i++) {
      let c = str.charCodeAt(i);
      if (c >= 0xd800 && c <= 0xdbff && i + 1 < str.length) {
        const lo = str.charCodeAt(i + 1);
        if (lo >= 0xdc00 && lo <= 0xdfff) {
          c = 0x10000 + ((c - 0xd800) << 10) + (lo - 0xdc00);
          i++;
        }
      }
      if (c < 0x80) out.push(c);
      else if (c < 0x800) out.push(0xc0 | (c >> 6), 0x80 | (c & 0x3f));
      else if (c < 0x10000) out.push(0xe0 | (c >> 12), 0x80 | ((c >> 6) & 0x3f), 0x80 | (c & 0x3f));
      else out.push(0xf0 | (c >> 18), 0x80 | ((c >> 12) & 0x3f), 0x80 | ((c >> 6) & 0x3f), 0x80 | (c & 0x3f));
    }
    return new Uint8Array(out);
  };

  const bytesToUtf8 = (bytes) => {
    let out = '';
    for (let i = 0; i < bytes.length; ) {
      const b0 = bytes[i];
      let cp;
      if (b0 < 0x80) { cp = b0; i += 1; }
      else if (b0 < 0xe0) { cp = ((b0 & 0x1f) << 6) | (bytes[i + 1] & 0x3f); i += 2; }
      else if (b0 < 0xf0) { cp = ((b0 & 0x0f) << 12) | ((bytes[i + 1] & 0x3f) << 6) | (bytes[i + 2] & 0x3f); i += 3; }
      else { cp = ((b0 & 0x07) << 18) | ((bytes[i + 1] & 0x3f) << 12) | ((bytes[i + 2] & 0x3f) << 6) | (bytes[i + 3] & 0x3f); i += 4; }
      if (cp > 0xffff) {
        cp -= 0x10000;
        out += String.fromCharCode(0xd800 + (cp >> 10), 0xdc00 + (cp & 0x3ff));
      } else out += String.fromCharCode(cp);
    }
    return out;
  };

  const b64FromBytes = (bytes) => {
    let out = '';
    for (let i = 0; i < bytes.length; i += 3) {
      const b0 = bytes[i];
      const b1 = i + 1 < bytes.length ? bytes[i + 1] : 0;
      const b2 = i + 2 < bytes.length ? bytes[i + 2] : 0;
      out += B64_CHARS[b0 >> 2];
      out += B64_CHARS[((b0 & 3) << 4) | (b1 >> 4)];
      out += i + 1 < bytes.length ? B64_CHARS[((b1 & 15) << 2) | (b2 >> 6)] : '=';
      out += i + 2 < bytes.length ? B64_CHARS[b2 & 63] : '=';
    }
    return out;
  };

  const bytesFromB64 = (str) => {
    str = String(str).replace(/[\s=]+/g, '');
    const out = [];
    let buffer = 0, bits = 0;
    for (let i = 0; i < str.length; i++) {
      const v = B64_CHARS.indexOf(str[i]);
      if (v < 0) throw new Error('base64Decode 含非法字符');
      buffer = (buffer << 6) | v;
      bits += 6;
      if (bits >= 8) { bits -= 8; out.push((buffer >> bits) & 0xff); }
    }
    return new Uint8Array(out);
  };

  const hexToBytes = (hex) => {
    if (typeof hex !== 'string' || hex.length % 2 !== 0) throw new Error('hexToBytes 需要偶数长度的 hex 字符串');
    const out = new Uint8Array(hex.length / 2);
    for (let i = 0; i < out.length; i++) {
      const v = parseInt(hex.substr(i * 2, 2), 16);
      if (Number.isNaN(v)) throw new Error('hexToBytes 含非法字符');
      out[i] = v;
    }
    return out;
  };

  const bytesToHex = (bytes) => {
    let s = '';
    for (let i = 0; i < bytes.length; i++) s += (bytes[i] < 16 ? '0' : '') + bytes[i].toString(16);
    return s;
  };

  const toB64 = (data) => (typeof data === 'string' ? b64FromBytes(utf8ToBytes(data)) : b64FromBytes(data));

  // ---------- 公开 API ----------
  globalThis.md5Hex = (t) => host('__md5Hex')(String(t));
  globalThis.sha256Hex = (t) => host('__sha256Hex')(String(t));
  globalThis.hmacSha256Hex = (k, t) => host('__hmacSha256Hex')(String(k), String(t));

  globalThis.base64Encode = toB64;
  globalThis.base64Decode = bytesFromB64;
  globalThis.base64ToUtf8 = (s) => bytesToUtf8(bytesFromB64(s));

  globalThis.hexToBytes = hexToBytes;
  globalThis.bytesToHex = bytesToHex;
  globalThis.utf8ToBytes = utf8ToBytes;
  globalThis.bytesToUtf8 = bytesToUtf8;

  globalThis.aesEcbEncryptB64 = (data, key) => host('__aesEcbEncryptB64')(toB64(data), toB64(key));
  globalThis.aesEcbDecryptB64 = (data, key) => host('__aesEcbDecryptB64')(toB64(data), toB64(key));
  globalThis.aesEcbDecrypt = (data, key) =>
    bytesFromB64(host('__aesEcbDecryptB64')(typeof data === 'string' ? data : b64FromBytes(data), toB64(key)));
  globalThis.aesCbcEncryptB64 = (data, key, iv) => host('__aesCbcEncryptB64')(toB64(data), toB64(key), toB64(iv));
  globalThis.aesCbcDecryptB64 = (data, key, iv) => host('__aesCbcDecryptB64')(toB64(data), toB64(key), toB64(iv));

  globalThis.urlEncode = encodeURIComponent;
  globalThis.urlDecode = decodeURIComponent;
  globalThis.timestamp = () => Math.floor(Date.now() / 1000);
  globalThis.timestampMs = () => Date.now();
  globalThis.randomBytes = (n) => {
    const out = new Uint8Array(n);
    for (let i = 0; i < n; i++) out[i] = Math.floor(Math.random() * 256);
    return out;
  };
  globalThis.log = (...args) => host('__log')(args.map((a) => String(a)).join(' '));
  globalThis.sleep = (ms) => new Promise((r) => setTimeout(r, Math.min(Number(ms) || 0, 5000)));

  // ---------- http 桥 ----------
  const buildQuery = (params) => {
    if (!params) return '';
    const parts = [];
    for (const k of Object.keys(params)) {
      const v = params[k];
      if (v === undefined || v === null) continue;
      parts.push(encodeURIComponent(k) + '=' + encodeURIComponent(String(v)));
    }
    return parts.join('&');
  };

  const doRequest = async (method, url, opts) => {
    opts = opts || {};
    let full = String(url);
    const q = buildQuery(opts.params);
    if (q) full += (full.indexOf('?') >= 0 ? '&' : '?') + q;
    const headers = opts.headers || {};
    let body = null;
    if (opts.json !== undefined) {
      body = JSON.stringify(opts.json);
      headers['Content-Type'] = headers['Content-Type'] || 'application/json';
    } else if (opts.body !== undefined) {
      body = typeof opts.body === 'string' ? opts.body : bytesToUtf8(opts.body);
    }
    const raw = host('__httpRequest')(method, full, JSON.stringify(headers), body || '');
    return JSON.parse(raw);
  };

  globalThis.http = {
    get: (url, opts) => doRequest('GET', url, opts),
    post: (url, opts) => doRequest('POST', url, opts),
  };

  // ---------- 调用入口 ----------
  globalThis.__invoke = async (stage, paramsJson) => {
    if (!registered) throw new Error('源脚本未调用 registerSource');
    const fn = registered[stage];
    if (typeof fn !== 'function') throw new Error('源未实现阶段: ' + stage);
    const params = JSON.parse(paramsJson || '{}');
    const result = await fn(params);
    return JSON.stringify(result === undefined ? null : result);
  };
})();
