import struct

RES_STRING_POOL_TYPE = 0x0001
RES_XML_TYPE = 0x0003
RES_XML_START_ELEMENT_TYPE = 0x0102
UTF8_FLAG = 0x100
TYPE_STRING = 0x03


def _read_len16(buf, off):
    v = struct.unpack_from('<H', buf, off)[0]
    if v & 0x8000:
        v2 = struct.unpack_from('<H', buf, off + 2)[0]
        return ((v & 0x7fff) << 16) | v2, 4
    return v, 2


def _read_len8(buf, off):
    v = buf[off]
    if v & 0x80:
        return ((v & 0x7f) << 8) | buf[off + 1], 2
    return v, 1


def parse_pool(buf, off):
    typ, hsz, size = struct.unpack_from('<HHI', buf, off)
    if typ != RES_STRING_POOL_TYPE:
        raise ValueError('not a string pool chunk at %d' % off)
    count, style_count, flags, strings_start, styles_start = struct.unpack_from('<IIIII', buf, off + 8)
    utf8 = (flags & UTF8_FLAG) != 0
    offsets = struct.unpack_from('<%dI' % count, buf, off + hsz)
    strings = []
    for idx, o in enumerate(offsets):
        p = off + strings_start + o
        if utf8:
            n16, adv = _read_len8(buf, p)
            p += adv
            n8, adv2 = _read_len8(buf, p)
            p += adv2
            strings.append(buf[p:p + n8].decode('utf-8'))
        else:
            n, adv = _read_len16(buf, p)
            p += adv
            strings.append(buf[p:p + n * 2].decode('utf-16-le'))
    return {
        'offset': off, 'header_size': hsz, 'size': size, 'count': count,
        'style_count': style_count, 'flags': flags, 'utf8': utf8,
        'strings_start': strings_start, 'styles_start': styles_start,
        'offsets': offsets, 'strings': strings,
        'data': buf[off + strings_start:off + size],
        'styles': buf[off + styles_start:off + size] if styles_start else b'',
    }


def encode_string(s, utf8):
    if utf8:
        data = s.encode('utf-8')
        n8 = len(data)
        n16 = len(s.encode('utf-16-le')) // 2
        out = bytearray()
        if n16 >= 0x80:
            out += bytes([(n16 >> 8) | 0x80, n16 & 0xff])
        else:
            out += bytes([n16])
        if n8 >= 0x80:
            out += bytes([(n8 >> 8) | 0x80, n8 & 0xff])
        else:
            out += bytes([n8])
        out += data + b'\x00'
        return bytes(out)
    data = s.encode('utf-16-le')
    n = len(data) // 2
    out = bytearray()
    if n >= 0x8000:
        out += struct.pack('<HH', (n >> 16) | 0x8000, n & 0xffff)
    else:
        out += struct.pack('<H', n)
    out += data + b'\x00\x00'
    return bytes(out)


def quote(s, utf8):
    return struct.pack('<I', len(s))


def _pad4(n):
    return (4 - (n % 4)) % 4


def pool_add_string(pool, new_string):
    """Return (new_pool_bytes, index_of_new_string)."""
    if new_string in pool['strings']:
        return None, pool['strings'].index(new_string)
    utf8 = pool['utf8']
    count = pool['count']
    data = bytearray(pool['data'])
    # strip trailing padding to find real end of last string
    enc = encode_string(new_string, utf8)
    new_offsets = list(pool['offsets']) + [len(data)]
    data += enc
    while len(data) % 4 != 0:
        data += b'\x00'
    hsz = pool['header_size']
    strings_start = hsz + 4 * (count + 1)
    size = strings_start + len(data)
    head = struct.pack('<HHIIIIII', RES_STRING_POOL_TYPE, hsz, size, count + 1,
                       pool['style_count'], pool['flags'], strings_start, 0)
    out = bytearray(head)
    out += struct.pack('<%dI' % (count + 1), *new_offsets)
    out += data
    assert len(out) == size
    return bytes(out), count


def iter_chunks(buf, start=8):
    off = start
    while off + 8 <= len(buf):
        typ, hsz, size = struct.unpack_from('<HHI', buf, off)
        if size < 8:
            break
        yield typ, hsz, size, off
        off += size


def set_application_name(manifest, new_name):
    typ, hsz, total = struct.unpack_from('<HHI', manifest, 0)
    if typ != RES_XML_TYPE:
        raise ValueError('not AXML')
    pool = parse_pool(manifest, 8)
    new_pool_bytes, new_index = pool_add_string(pool, new_name)
    body = bytearray(manifest[8 + pool['size']:])
    base = pool['offset'] + pool['size']
    body_offset = 8 + (len(new_pool_bytes) if new_pool_bytes else pool['size'])
    if new_pool_bytes is None:
        raise AssertionError('pool unchanged not handled')

    changed = 0
    buf = bytes(body)
    for t, hs, sz, off in iter_chunks(buf, 0):
        if t != RES_XML_START_ELEMENT_TYPE:
            continue
        node_off = off
        _, _, _ = struct.unpack_from('<HHI', buf, node_off)
        ns_idx, name_idx = struct.unpack_from('<II', buf, node_off + hs)
        name = pool['strings'][name_idx] if name_idx < len(pool['strings']) else ''
        if name != 'application':
            continue
        attr_start, attr_size, attr_count = struct.unpack_from('<HHH', buf, node_off + hs + 8)
        attrs = node_off + hs + attr_start
        for i in range(attr_count):
            a = attrs + i * attr_size
            ans, aname, araw = struct.unpack_from('<III', buf, a)
            an = pool['strings'][aname] if aname < len(pool['strings']) else ''
            tsize, res0, dtype, ddata = struct.unpack_from('<HBBI', buf, a + 12)
            if an == 'name':
                # rewrite raw value + typed string value to new index
                struct.pack_into('<I', body, a - 0 + 8, new_index)  # rawValue
                struct.pack_into('<I', body, a + 16, new_index)     # typedValue.data
                changed += 1
    if changed == 0:
        raise ValueError('application name attribute not found')

    out = bytearray()
    out += struct.pack('<HHI', RES_XML_TYPE, hsz, 0)
    if new_pool_bytes is None:
        out += manifest[8:8 + pool['size']]
    else:
        out += new_pool_bytes
    out += bytes(body)
    struct.pack_into('<I', out, 4, len(out))
    return bytes(out), new_index, changed
