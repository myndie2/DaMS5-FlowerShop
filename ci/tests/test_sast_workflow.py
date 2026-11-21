"""Exercise SAST report handling without a scanner, registry, or credentials."""
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import unittest

SCRIPT = Path(__file__).resolve().parents[1] / 'run-sast.py'
FAKE = r'''import json, os, sys
from pathlib import Path
args = sys.argv[1:]
out = Path(next(a.split('=', 1)[1] for a in args if a.startswith('--json-output=')))
sarif = Path(next(a.split('=', 1)[1] for a in args if a.startswith('--sarif-output=')))
mode = os.environ.get('FAKE_MODE', '')
is_probe = out.name == 'self-test.json'
if mode == 'engine-error': sys.exit(2)
if is_probe:
    results = [{'path': 'Probe.java'}, {'path': 'probe.ts'}]
    if mode == 'missing-ts-probe': results.pop()
    if mode == 'no-probe-detection': results = []
    status = 1 if results else 0
else:
    results = [{'path': 'src/App.java'}] if mode == 'finding' else []
    status = 1 if results else 0
    if mode == 'inconsistent-status': status = 1
errors = [{'type': 'Syntax error'}] if mode == 'parse-error' else []
scanned = ['src/App.java', 'frontend/app.tsx']
if mode == 'missing-typescript': scanned.pop()
if mode != 'missing-report':
    out.write_text(json.dumps({'results':results, 'errors':errors, 'paths':{'scanned':scanned}}))
    sarif.write_text(json.dumps({'runs':[{}]}))
sys.exit(status)
'''


class SastWorkflowTest(unittest.TestCase):
    def execute(self, mode='', corrupt=False):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / 'ci').mkdir()
            shutil.copyfile(SCRIPT, root / 'ci/run-sast.py')
            rules = root / '.semgrep/rules'
            rules.mkdir(parents=True)
            sums = []
            for name in ('java.yml', 'typescript.yml'):
                path = rules / name
                path.write_text('rules: []\n')
                digest = hashlib.sha256(path.read_bytes()).hexdigest()
                sums.append(f'{digest}  .semgrep/rules/{name}\n')
            (rules / 'SHA256SUMS').write_text(''.join(sums))
            if corrupt:
                (rules / 'java.yml').write_text('modified\n')
            bin_dir = root / 'bin'
            bin_dir.mkdir()
            fake = bin_dir / 'semgrep'
            fake.write_text('#!' + sys.executable + '\n' + FAKE)
            fake.chmod(0o755)
            env = os.environ.copy()
            env.pop('SAST_REPORT_DIR', None)
            env.update(PATH=str(bin_dir) + os.pathsep + env['PATH'], FAKE_MODE=mode)
            result = subprocess.run([sys.executable, str(root / 'ci/run-sast.py')],
                                    env=env, capture_output=True, text=True)
            reports = {p.name:json.loads(p.read_text()) for p in
                       (root / 'ci-reports/sast').glob('*.json')}
            return result.returncode, reports

    def test_clean_project_succeeds_after_both_synthetic_detections(self):
        code, reports = self.execute()
        self.assertEqual(code, 0)
        self.assertEqual(len(reports['self-test.json']['results']), 2)
        self.assertEqual(reports['semgrep.json']['results'], [])

    def test_real_finding_blocks_and_preserves_report(self):
        code, reports = self.execute('finding')
        self.assertEqual(code, 1)
        self.assertTrue(reports['semgrep.json']['results'])

    def test_scanner_error_cannot_pass(self):
        self.assertEqual(self.execute('engine-error')[0], 2)

    def test_missing_or_inconsistent_report_cannot_pass(self):
        for mode in ('missing-report', 'inconsistent-status', 'parse-error'):
            with self.subTest(mode=mode):
                self.assertEqual(self.execute(mode)[0], 2)

    def test_synthetic_detection_requires_both_languages(self):
        for mode in ('missing-ts-probe', 'no-probe-detection'):
            with self.subTest(mode=mode):
                self.assertEqual(self.execute(mode)[0], 2)

    def test_project_requires_java_and_typescript_coverage(self):
        self.assertEqual(self.execute('missing-typescript')[0], 2)

    def test_rule_checksum_mismatch_blocks_before_scan(self):
        code, reports = self.execute(corrupt=True)
        self.assertEqual(code, 2)
        self.assertEqual(reports, {})


if __name__ == '__main__':
    unittest.main()
