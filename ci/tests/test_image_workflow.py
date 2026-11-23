"""Exercise publication guards and failure paths without a registry or credentials."""
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

SCRIPT = Path(__file__).resolve().parents[1] / 'build-scan-image.sh'
FAKE = r'''#!/usr/bin/env python3
import os, sys
from pathlib import Path
command = Path(sys.argv[0]).name
args = sys.argv[1:]
with open(os.environ['CALL_LOG'], 'a') as log:
    log.write(command + ' ' + ' '.join(args) + '\n')
if command == 'buildah' and args[0] == 'build':
    sys.exit(int(os.environ.get('BUILD_STATUS', '0')))
if command == 'buildah' and args[0] == 'push':
    assert args[-1].startswith('docker-archive:'), 'Remote buildah push forbidden'
    Path(args[-1].split(':')[1]).write_bytes(b'the-built-image')
if command == 'trivy':
    archive = Path(args[args.index('--input') + 1])
    assert archive.read_bytes() == b'the-built-image'
    Path(args[args.index('--output') + 1]).write_text('test scan report\n')
    sys.exit(int(os.environ.get('SCAN_STATUS', '0')))
if command == 'skopeo' and args[0] == 'login':
    sys.stdin.read()  # Never echo the password.
    sys.exit(int(os.environ.get('LOGIN_STATUS', '0')))
if command == 'skopeo' and args[0] == 'copy':
    assert args[-1].startswith('docker://registry.gitlab.com/laysa66/flowershop-images/')
    assert Path(args[-2].removeprefix('docker-archive:')).read_bytes() == b'the-built-image'
    if os.environ.get('COPY_STATUS'):
        sys.exit(int(os.environ['COPY_STATUS']))
    digest = 'invalid' if os.environ.get('INVALID_DIGEST') else 'sha256:' + 'a' * 64
    Path(args[args.index('--digestfile') + 1]).write_text(digest)
'''


class ImageWorkflowTest(unittest.TestCase):
    def run_workflow(self, overrides=None):
        with tempfile.TemporaryDirectory() as root:
            root = Path(root)
            bin_dir = root / 'bin'
            bin_dir.mkdir()
            temp_dir = root / 'tmp'
            temp_dir.mkdir()
            for name in ('buildah', 'trivy', 'skopeo'):
                command = bin_dir / name
                command.write_text(FAKE.replace("#!/usr/bin/env python3", "#!" + str(Path(sys.executable).resolve()), 1))
                command.chmod(0o755)
            (root / 'hello').mkdir()
            (root / 'hello/Dockerfile').write_text('FROM scratch\n')
            # A stale digest must not survive a branch build or failed scan.
            (root / 'image-digest.txt').write_text('stale')
            env = {
                'PATH': str(bin_dir) + os.pathsep + os.environ['PATH'],
                'TMPDIR': str(temp_dir), 'CALL_LOG': str(root / 'calls'),
                'CI_PROJECT_DIR': str(root), 'CI_COMMIT_SHA': 'b' * 40,
                'CI_JOB_ID': '123', 'CI_PIPELINE_SOURCE': 'push',
                'CI_COMMIT_BRANCH': 'feature/test', 'CI_COMMIT_REF_PROTECTED': 'false',
                'IMAGE_SERVICE': 'hello', 'IMAGE_CONTEXT': 'hello',
                'IMAGE_DIGEST_FILE': 'image-digest.txt',
                'EXTERNAL_REGISTRY': 'registry.gitlab.com',
                'EXTERNAL_REGISTRY_IMAGE': 'registry.gitlab.com/laysa66/flowershop-images',
            }
            env.update(overrides or {})
            result = subprocess.run(['bash', str(SCRIPT)], env=env, text=True,
                                    stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
            calls = (root / 'calls').read_text() if (root / 'calls').exists() else ''
            digest = (root / 'image-digest.txt').read_text() if (root / 'image-digest.txt').exists() else None
            self.assertEqual(list(temp_dir.iterdir()), [], 'Temporary archive/auth/cache left behind')
            self.assertNotIn('fake-password', result.stdout + calls)
            return result.returncode, calls, digest

    def main_environment(self, **changes):
        return dict(CI_COMMIT_BRANCH='main', CI_COMMIT_REF_PROTECTED='true',
                    EXTERNAL_REGISTRY_USER='fake-user', EXTERNAL_REGISTRY_PASSWORD='fake-password',
                    **changes)

    def test_branch_without_credentials_builds_scans_but_never_publishes(self):
        code, calls, digest = self.run_workflow()
        self.assertEqual(code, 0)
        self.assertIn('trivy image', calls)
        self.assertNotIn('skopeo', calls)
        self.assertIsNone(digest)

    def test_merge_request_never_publishes_even_with_credentials(self):
        code, calls, digest = self.run_workflow(self.main_environment(CI_PIPELINE_SOURCE='merge_request_event'))
        self.assertEqual(code, 0)
        self.assertNotIn('skopeo', calls)
        self.assertIsNone(digest)

    def test_merge_request_child_never_publishes_even_with_credentials(self):
        code, calls, digest = self.run_workflow(
            self.main_environment(CI_PIPELINE_SOURCE='parent_pipeline', CI_MERGE_REQUEST_ID='123')
        )
        self.assertEqual(code, 0)
        self.assertIn('trivy image', calls)
        self.assertNotIn('skopeo', calls)
        self.assertIsNone(digest)

    def test_unprotected_main_never_publishes(self):
        env = self.main_environment()
        env['CI_COMMIT_REF_PROTECTED'] = 'false'
        code, calls, digest = self.run_workflow(env)
        self.assertEqual(code, 0)
        self.assertNotIn('skopeo', calls)
        self.assertIsNone(digest)

    def test_protected_main_publishes_only_after_successful_scan(self):
        code, calls, digest = self.run_workflow(self.main_environment())
        self.assertEqual(code, 0)
        self.assertLess(calls.index('trivy image'), calls.index('skopeo login'))
        self.assertLess(calls.index('skopeo login'), calls.index('skopeo copy'))
        self.assertEqual(digest, 'sha256:' + 'a' * 64 + '\n')

    def test_failed_scan_blocks_publication(self):
        for status in ('1', '2'):
            with self.subTest(status=status):
                code, calls, digest = self.run_workflow(self.main_environment(SCAN_STATUS=status))
                self.assertNotEqual(code, 0)
                self.assertNotIn('skopeo', calls)
                self.assertIsNone(digest)

    def test_failed_build_blocks_scan_and_publication(self):
        code, calls, digest = self.run_workflow(self.main_environment(BUILD_STATUS='125'))
        self.assertNotEqual(code, 0)
        self.assertNotIn('trivy', calls)
        self.assertNotIn('skopeo', calls)
        self.assertIsNone(digest)

    def test_failed_login_or_copy_or_invalid_digest_cannot_create_deployment_artifact(self):
        for changes in ({'LOGIN_STATUS': '1'}, {'COPY_STATUS': '1'}, {'INVALID_DIGEST': '1'}):
            with self.subTest(changes=changes):
                code, _, digest = self.run_workflow(self.main_environment(**changes))
                self.assertNotEqual(code, 0)
                self.assertIsNone(digest)

    def test_missing_main_credentials_fail_before_build(self):
        env = self.main_environment()
        del env['EXTERNAL_REGISTRY_PASSWORD']
        code, calls, digest = self.run_workflow(env)
        self.assertNotEqual(code, 0)
        self.assertNotIn('buildah build', calls)
        self.assertIsNone(digest)

    def test_polytech_destination_is_rejected(self):
        env = self.main_environment()
        env['EXTERNAL_REGISTRY'] = 'gitlab.polytech.umontpellier.fr:5050'
        code, calls, digest = self.run_workflow(env)
        self.assertNotEqual(code, 0)
        self.assertNotIn('skopeo', calls)
        self.assertIsNone(digest)


if __name__ == '__main__':
    unittest.main()
