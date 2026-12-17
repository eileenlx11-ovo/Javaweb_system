"""生成选课系统源码包，并逐文件核对归档内容。"""
import argparse
from pathlib import Path
from tempfile import NamedTemporaryFile
from zipfile import ZIP_DEFLATED, ZipFile


def main():
    root = Path(__file__).resolve().parents[1]
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', type=Path, default=root / '选课系统-Listener操作日志.zip')
    target = parser.parse_args().output.resolve()
    files = [root / name for name in ('README.md', 'THIRD-PARTY.md', '.gitignore', 'docs/api.md')]
    for folder in ('backend', 'frontend', 'scripts', 'config', 'tests'):
        for path in (root / folder).rglob('*'):
            if not path.is_file() or '__pycache__' in path.parts or path.suffix in ('.pyc', '.class'):
                continue
            if path.suffix in ('.db', '.zip', '.log') or path.name.endswith('.migration-admin.txt'):
                continue
            files.append(path)
    names = {'student-registration/' + p.relative_to(root).as_posix(): p for p in files}
    with NamedTemporaryFile(dir=target.parent, prefix='registration-', suffix='.tmp', delete=False) as handle:
        temporary = Path(handle.name)
    try:
        with ZipFile(temporary, 'w', compression=ZIP_DEFLATED) as archive:
            for name in sorted(names):
                archive.write(names[name], name)
        with ZipFile(temporary) as archive:
            if archive.testzip() is not None or sorted(archive.namelist()) != sorted(names):
                raise ValueError('ZIP 目录或校验和错误')
            for name, path in names.items():
                if archive.read(name) != path.read_bytes():
                    raise ValueError('压缩后内容不一致 ' + name)
        temporary.replace(target)
    finally:
        temporary.unlink(missing_ok=True)
    print(f'PACKAGE OK: {target}')
    print(f'{len(names)} files, {target.stat().st_size} bytes; byte-for-byte verified')


if __name__ == '__main__':
    main()
