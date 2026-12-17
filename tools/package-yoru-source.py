from pathlib import Path
import hashlib
import sys
import zipfile

root=Path(__file__).resolve().parents[1]
# Tsuyu 1.23: версия из аргумента, архив рядом с APK. Пример: package-yoru-source.py 1.23
version=sys.argv[1] if len(sys.argv)>1 else '1.0'
(root/'apk-output').mkdir(exist_ok=True)
output=root/'apk-output'/f'Tsuyu-{version}-source.zip'
paths=[root/'AGENTS.md',root/'README.md',root/'.github/workflows/build-apk.yml',root/'tools/package-yoru-source.py',root/'tools/check-yoru-update.py',root/'tools/yoru-release-key.py',root/'tools/split_real_multidex.py',root/'handoff'/f'TSUYU-{version}-BUILD.ru.md']
paths.extend([root/'handoff/YORU-FUTURE-IDEAS-2026-09-09.ru.md',root/'handoff/YORU-VK-CLOUD-ASSESSMENT-2026-09-09.ru.md'])
for name in ['build.gradle','settings.gradle','gradle.properties','gradlew','gradlew.bat','CHANGELOG.ru.md']:
    paths.append(root/'yoru-android'/name)
paths.extend((root/'yoru-android/gradle').rglob('*'))
paths.extend((root/'yoru-android/app/src').rglob('*'))
paths.extend((root/'admin/src').rglob('*'))
paths.extend([root/'admin/build.gradle',root/'yoru-android/app/build.gradle',root/'yoru-android/app/proguard-rules.pro',root/'yoru-android/app/obfuscation-dictionary.txt',root/'yoru-android/app/class-dictionary.txt',root/'yoru-android/app/package-dictionary.txt',root/'yoru-android/owner-signing/certificate-sha256.txt'])
with zipfile.ZipFile(output,'w',zipfile.ZIP_DEFLATED,compresslevel=9) as archive:
    for path in sorted(set(paths)):
        if path.is_file():
            name=path.relative_to(root).as_posix()
            assert name.endswith('owner-signing/certificate-sha256.txt') or not any(x in name for x in ['owner-signing','signing.properties','.jks','.p12','.apk','node_modules'])
            archive.write(path,name)
with zipfile.ZipFile(output) as archive:
    assert archive.testzip() is None
checksum=hashlib.sha256(output.read_bytes()).hexdigest()
Path(str(output)+'.sha256').write_text(checksum+'  '+output.relative_to(root).as_posix()+'\n')
print(output.name,checksum)
