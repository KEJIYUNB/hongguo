import argparse
import json
import re
import struct
import zipfile
from pathlib import Path


def dex_strings(data):
    count, offset = struct.unpack_from('<II', data, 56)
    output = []
    for index in range(count):
        start = struct.unpack_from('<I', data, offset + 4 * index)[0]
        while data[start] & 128:
            start += 1
        start += 1
        end = data.index(b'\0', start)
        output.append(data[start:end].decode('utf-8', errors='replace'))
    return output


def class_names(data, strings):
    count, offset = struct.unpack_from('<II', data, 64)
    types = [strings[struct.unpack_from('<I', data, offset + 4 * index)[0]] for index in range(count)]
    count, offset = struct.unpack_from('<II', data, 96)
    return [types[struct.unpack_from('<I', data, offset + 32 * index)[0]] for index in range(count)]


def select(apk, source, output):
    texts = [path.read_text(errors='replace') for path in source.rglob('*.kt')]
    hint_file = Path(__file__).resolve().parents[1] / 'target-class-hints-74964.txt'
    if hint_file.is_file():
        texts.append(hint_file.read_text())
    merged = '\n'.join(texts)
    names = set(re.findall(r'\b(?:[a-z][\w$]*\.)+[A-Za-z_$][\w$]*', merged))
    descriptor_candidates = {'L' + name.replace('.', '/') + ';' for name in names}
    prefixes = (
        'Lcom/dragon/read/component/seriessdk/',
        'Lcom/dragon/read/pages/main/',
        'Lcom/dragon/read/pages/mine/',
        'Lcom/dragon/read/pages/settings/',
        'Lcom/dragon/read/base/ui/',
        'Lcom/ss/android/videoshop/',
        'Lcom/ss/ttvideoengine/',
    )
    selected = set()
    all_names = set()
    with zipfile.ZipFile(apk) as archive:
        for entry in archive.namelist():
            if not re.fullmatch(r'classes\d*\.dex', entry):
                continue
            data = archive.read(entry)
            strings = dex_strings(data)
            for name in class_names(data, strings):
                all_names.add(name)
                if name in descriptor_candidates or name.startswith(prefixes) or name.split('$')[0] + ';' in descriptor_candidates:
                    selected.add(name)
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text('\n'.join(sorted(selected)) + '\n')
    print(json.dumps({'hostClasses': len(all_names), 'selected': len(selected), 'sourceFiles': len(texts)}, ensure_ascii=False))


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('apk', type=Path)
    parser.add_argument('source', type=Path)
    parser.add_argument('output', type=Path)
    args = parser.parse_args()
    select(args.apk, args.source, args.output)
