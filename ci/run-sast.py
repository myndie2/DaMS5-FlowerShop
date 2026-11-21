#!/usr/bin/env python3
"""Run the pinned local Semgrep rules and fail closed on incomplete scans."""
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[1]
REPORTS = Path(os.environ.get('SAST_REPORT_DIR', ROOT / 'ci-reports/sast')).resolve()
RULES = [ROOT / '.semgrep/rules/java.yml', ROOT / '.semgrep/rules/typescript.yml']


def read_report(path):
    report = json.loads(path.read_text())
    if not isinstance(report.get('results'), list) or not isinstance(report.get('errors'), list):
        raise ValueError('Rapport Semgrep incomplet')
    return report


def verify_rules():
    checksums = {}
    for line in (ROOT / '.semgrep/rules/SHA256SUMS').read_text().splitlines():
        if line.strip():
            digest, name = line.split(maxsplit=1)
            checksums[name.lstrip('*')] = digest
    for rule in RULES:
        expected = checksums[rule.relative_to(ROOT).as_posix()]
        if hashlib.sha256(rule.read_bytes()).hexdigest() != expected:
            raise ValueError('Somme de contrôle incorrecte : ' + rule.name)


def scan(target, basename, extra=()):
    path = REPORTS / (basename + '.json')
    sarif = REPORTS / (basename + '.sarif')
    path.unlink(missing_ok=True)
    sarif.unlink(missing_ok=True)
    command = ['semgrep', 'scan']
    for rule in RULES:
        command += ['--config', str(rule)]
    command += ['--metrics=off', '--disable-version-check', '--strict', '--error',
                '--json-output=' + str(path), '--sarif-output=' + str(sarif)]
    command += list(extra) + [str(target)]
    status = subprocess.run(command, cwd=ROOT, check=False).returncode
    if status not in (0, 1):
        raise ValueError('Erreur du scanner, code ' + str(status))
    report = read_report(path)
    if report['errors']:
        raise ValueError('Analyse incomplète : consulter errors dans ' + path.name)
    sarif_report = json.loads(sarif.read_text())
    if not isinstance(sarif_report.get('runs'), list) or not sarif_report['runs']:
        raise ValueError('Rapport SARIF incomplet')
    if (status == 1) != bool(report['results']):
        raise ValueError('Code de sortie incohérent avec les détections')
    return status, report


def main():
    REPORTS.mkdir(parents=True, exist_ok=True)
    os.environ['SEMGREP_SEND_METRICS'] = 'off'
    os.environ['SEMGREP_ENABLE_VERSION_CHECK'] = '0'
    verify_rules()
    with tempfile.TemporaryDirectory(prefix='flowershop-sast-') as directory:
        probe = Path(directory)
        (probe / 'Probe.java').write_text('''import java.security.MessageDigest;
class Probe {
    Object unsafeDigest() throws Exception {
        return MessageDigest.getInstance("MD5");
    }
}
''')
        (probe / 'probe.ts').write_text('eval(window.location.hash);\n')
        status, report = scan(probe, 'self-test', ['--no-git-ignore'])
        extensions = {Path(item['path']).suffix for item in report['results']}
        if status != 1 or not {'.java', '.ts'}.issubset(extensions):
            raise ValueError('Contrôle synthétique incomplet : détection Java ET TypeScript attendue')
    print('Contrôle synthétique Java et TypeScript réussi.', flush=True)
    excludes = ['ci-reports/**', '.semgrep/**', '**/node_modules/**',
                '**/build/**', '**/dist/**', '**/.gradle/**', '**/.expo/**',
                '**/dist-android/**']
    args = [arg for pattern in excludes for arg in ('--exclude', pattern)]
    status, report = scan(ROOT, 'semgrep', args)
    scanned = report.get('paths', {}).get('scanned', [])
    if not any(Path(path).suffix == '.java' for path in scanned):
        raise ValueError('Aucun fichier Java analysé')
    if not any(Path(path).suffix in ('.ts', '.tsx') for path in scanned):
        raise ValueError('Aucun fichier TypeScript analysé')
    print(f"SAST : {len(scanned)} fichiers, {len(report['results'])} détection(s).", flush=True)
    return status


if __name__ == '__main__':
    try:
        sys.exit(main())
    except (OSError, ValueError, KeyError, TypeError) as error:
        print('Échec SAST : ' + str(error), file=sys.stderr)
        sys.exit(2)
