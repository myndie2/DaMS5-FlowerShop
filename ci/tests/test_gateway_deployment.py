"""Exercise deployment gates and rollback without credentials or a live cluster."""
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]
SCRIPT = ROOT / 'ci/deploy-api-gateway.sh'
FAKE = r'''#!/usr/bin/env python3
import json, os, sys
from pathlib import Path
args = sys.argv[1:]
name = Path(sys.argv[0]).name
with open(os.environ['CALL_LOG'], 'a') as f:
    f.write(json.dumps([name] + args) + '\n')
scenario = os.environ.get('SCENARIO', '')
if name == 'curl':
    url = args[-1]
    code = '200' if url.endswith('/public/info') else '401' if url.endswith('/user/profile') else '404'
    if scenario == 'smoke_failure' and url.endswith('/public/info'):
        code = '503'
    if scenario == 'transient' and url.endswith('/public/info'):
        previous = [json.loads(line) for line in Path(os.environ['CALL_LOG']).read_text().splitlines()]
        if sum(call[0] == 'curl' for call in previous) == 1:
            code = '503'
    if scenario == 'auth_regression' and url.endswith('/user/profile'):
        code = '200' 
    print(code, end='')
    sys.exit(0)
if args[:2] == ['config', 'current-context']:
    print(os.environ.get('FAKE_CONTEXT', 'dams5-02'))
    sys.exit(0)
if args and args[0].startswith('--request-timeout='):
    args = args[1:]
if args[:1] == ['-n']:
    args = args[2:]
if args[:1] == ['kustomize']:
    text = (Path(args[1]) / 'api-gateway.yaml').read_text()
    print(text.replace('registry.gitlab.com/laysa66/flowershop-images/api-gateway:ci-managed', os.environ['GATEWAY_IMAGE']))
elif args[:3] == ['get', 'deployment', 'flowershop-api-gateway']:
    print(os.environ.get('PREVIOUS_REVISION', '2'), end='')
elif args[:2] == ['get', 'deployment']:
    print('0' if scenario == 'config_down' and args[2] == 'flowershop-config-server' else '1')
elif args[:3] == ['get', 'secret', 'flowershop-gateway-redis']:
    if scenario != 'missing_redis_secret':
        print('secret/flowershop-gateway-redis')
elif args[:3] == ['get', 'ingress', 'flowershop-api-gateway']:
    if os.environ.get('INGRESS_EXISTS', os.environ.get('PREVIOUS_REVISION', '2')):
        print('ingress/flowershop-api-gateway')
elif args[:3] == ['rollout', 'status', 'deployment/flowershop-api-gateway'] and scenario == 'rollout_failure':
    sys.exit(1)
'''


class GatewayDeploymentTest(unittest.TestCase):
    def run_deploy(self, **overrides):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            commands = root / 'bin'
            commands.mkdir()
            for command in ['kubectl', 'curl', 'sleep']:
                p = commands / command
                p.write_text(FAKE.replace('#!/usr/bin/env python3', '#!' + str(Path(sys.executable).resolve()), 1))
                p.chmod(0o755)
            env = dict(os.environ, PATH=str(commands) + os.pathsep + os.environ['PATH'],
                       CALL_LOG=str(root / 'calls'), KUBE_NAMESPACE='polytech-dams5-02',
                       GATEWAY_IMAGE='registry.gitlab.com/laysa66/flowershop-images/api-gateway@sha256:' + 'a' * 64)
            env.update(overrides)
            result = subprocess.run(['sh', str(SCRIPT)], cwd=ROOT, env=env, text=True,
                                    stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
            calls = [json.loads(line) for line in (root / 'calls').read_text().splitlines()] if (root / 'calls').exists() else []
            return result, calls

    def test_wrong_context_never_changes_cluster(self):
        result, calls = self.run_deploy(FAKE_CONTEXT='orbstack')
        self.assertNotEqual(result.returncode, 0)
        self.assertEqual(len(calls), 1)

    def test_transient_https_failure_is_retried_before_success(self):
        result, calls = self.run_deploy(SCENARIO='transient')
        self.assertEqual(result.returncode, 0, result.stdout)
        self.assertEqual(sum(call[0] == 'curl' for call in calls), 5)
        self.assertFalse(any('undo' in call for call in calls))

    def test_authentication_regression_fails_and_rolls_back(self):
        result, calls = self.run_deploy(SCENARIO='auth_regression')
        self.assertNotEqual(result.returncode, 0)
        self.assertTrue(any('undo' in call for call in calls))

    def test_invalid_digest_never_contacts_cluster(self):
        result, calls = self.run_deploy(GATEWAY_IMAGE='registry.gitlab.com/laysa66/flowershop-images/api-gateway:latest')
        self.assertNotEqual(result.returncode, 0)
        self.assertEqual(calls, [])

    def test_stopped_config_server_blocks_all_mutations(self):
        result, calls = self.run_deploy(SCENARIO='config_down')
        self.assertNotEqual(result.returncode, 0)
        self.assertIn('flowershop-config-server', result.stdout)
        self.assertFalse(any('apply' in call or 'create' in call or 'undo' in call for call in calls))

    def test_success_does_not_rotate_existing_secret_or_rollback(self):
        result, calls = self.run_deploy()
        self.assertEqual(result.returncode, 0, result.stdout)
        self.assertFalse(any('undo' in call or 'create' in call for call in calls))
        self.assertEqual(sum(call[0] == 'curl' for call in calls), 4)
        self.assertTrue(any("--selector=!gateway.ingress-only" in call for call in calls))

    def test_redis_secret_is_created_only_if_missing(self):
        result, calls = self.run_deploy(SCENARIO='missing_redis_secret')
        self.assertEqual(result.returncode, 0, result.stdout)
        creates = [call for call in calls if 'create' in call]
        self.assertEqual(len(creates), 1)
        self.assertTrue(any(value.startswith('--from-file=password=') for value in creates[0]))

    def test_failed_rollout_requests_previous_revision(self):
        result, calls = self.run_deploy(SCENARIO='rollout_failure')
        self.assertNotEqual(result.returncode, 0)
        self.assertTrue(any('undo' in call and '--to-revision=2' in call for call in calls))

    def test_failed_https_check_rolls_back(self):
        result, calls = self.run_deploy(SCENARIO='smoke_failure')
        self.assertNotEqual(result.returncode, 0)
        self.assertTrue(any('undo' in call for call in calls))

    def test_new_public_ingress_is_removed_even_with_existing_private_deployment(self):
        result, calls = self.run_deploy(SCENARIO='smoke_failure', INGRESS_EXISTS='')
        self.assertNotEqual(result.returncode, 0)
        self.assertTrue(any('undo' in call for call in calls))
        self.assertTrue(any('delete' in call for call in calls))

    def test_first_failed_deployment_removes_only_new_ingress(self):
        result, calls = self.run_deploy(SCENARIO='smoke_failure', PREVIOUS_REVISION='')
        self.assertNotEqual(result.returncode, 0)
        self.assertTrue(any('delete' in call and 'flowershop-api-gateway' in call for call in calls))
        self.assertFalse(any('undo' in call for call in calls))


if __name__ == '__main__':
    unittest.main()
