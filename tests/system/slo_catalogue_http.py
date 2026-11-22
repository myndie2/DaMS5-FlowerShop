"""Exercise real catalogue responses and metrics with an isolated PostgreSQL database."""
import base64
import http.client
import json
import math
import os
from pathlib import Path
import re
import secrets
import subprocess
import tempfile
import time
from contextlib import ExitStack

ROOT = Path(__file__).resolve().parents[2]
IMAGE = "postgres:17.6"
METRIC = "http_server_requests_seconds_count"


def docker(*args):
    return subprocess.check_output(["docker", *args], text=True, timeout=40).strip()


def stop_container(container):
    result = subprocess.run(["docker", "stop", "-t", "5", container],
                            capture_output=True, text=True, timeout=20)
    if result.returncode:
        # A container removed with --rm no longer needs stopping.
        inspected = subprocess.run(["docker", "inspect", container], capture_output=True, timeout=10)
        if inspected.returncode == 0:
            raise RuntimeError(f"Could not stop temporary container {container}")


def stop_java(process):
    if process.poll() is None:
        process.terminate()
        try:
            process.wait(timeout=15)
        except subprocess.TimeoutExpired:
            process.kill()
            process.wait(timeout=5)


def request(port, path, authorization=None):
    connection = http.client.HTTPConnection("127.0.0.1", port, timeout=15)
    try:
        headers = {} if authorization is None else {"Authorization": authorization}
        connection.request("GET", path, headers=headers)
        response = connection.getresponse()
        return response.status, response.read().decode(errors="replace")
    finally:
        connection.close()


def require_status(port, path, expected, authorization=None):
    status, body = request(port, path, authorization)
    if status != expected:
        raise AssertionError(f"{path}: expected HTTP {expected}, got {status}; body={body[:400]}")
    return body


def counters(port, authorization):
    body = require_status(port, "/actuator/prometheus", 200, authorization)
    values = {}
    for line in body.splitlines():
        if not line.startswith(METRIC + "{"):
            continue
        labels_text, sample = line[len(METRIC) + 1:].split("}", 1)
        labels = {key: json.loads('"' + value + '"') for key, value in
                  re.findall(r'(\w+)="((?:\\.|[^"\\])*)"', labels_text)}
        if labels.get("method") == "GET" and labels.get("uri") == "/products":
            status = labels["status"]
            values[status] = values.get(status, 0) + float(sample.split()[0])
    return values


def start_database(stack, directory):
    envfile = directory / "postgres.env"
    envfile.write_text("POSTGRES_DB=slo_catalogue\nPOSTGRES_USER=slo_catalogue\n"
                       "POSTGRES_PASSWORD=" + secrets.token_hex(24) + "\n")
    envfile.chmod(0o600)
    password = envfile.read_text().split("POSTGRES_PASSWORD=", 1)[1].strip()
    container = docker("run", "--rm", "-d", "--pull=never",
                       "--label", "flowershop.test=slo-catalogue",
                       "-p", "127.0.0.1::5432", "--env-file", str(envfile), IMAGE)
    stack.callback(stop_container, container)
    deadline = time.monotonic() + 60
    while time.monotonic() < deadline:
        probe = subprocess.run(["docker", "exec", container, "pg_isready", "-h", "127.0.0.1",
                                "-U", "slo_catalogue", "-d", "slo_catalogue"],
                               stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=5)
        if probe.returncode == 0:
            port = int(docker("port", container, "5432/tcp").rsplit(":", 1)[1])
            return container, port, password
        time.sleep(0.5)
    raise RuntimeError("Temporary PostgreSQL did not become ready")


def start_product(stack, directory, db_port, db_password, metrics_password):
    config = directory / "slo.properties"
    properties = {
        "spring.cloud.config.enabled": "false", "spring.cloud.bus.enabled": "false",
        "flowershop.logs.enabled": "false",
        "spring.datasource.url": f"jdbc:postgresql://127.0.0.1:{db_port}/slo_catalogue",
        "spring.datasource.username": "slo_catalogue", "spring.datasource.password": db_password,
        "spring.jpa.hibernate.ddl-auto": "none", "spring.flyway.enabled": "true",
        "spring.datasource.hikari.maximum-pool-size": "2",
        "spring.datasource.hikari.minimum-idle": "0",
        "spring.datasource.hikari.connection-timeout": "3000",
        "spring.security.oauth2.resourceserver.jwt.issuer-uri": "http://127.0.0.1:1/unused-realm",
        "spring.security.oauth2.resourceserver.jwt.jwk-set-uri": "http://127.0.0.1:1/unused-jwks",
        "flowershop.security.audience": "product-service",
        "flowershop.images.storage-prefix": "flowershop/slo-test",
        "flowershop.images.max-file-size": "5242880",
        "flowershop.images.cloudinary.cloud-name": "test-cloud",
        "flowershop.images.cloudinary.api-key": "test-key",
        "flowershop.images.cloudinary.api-secret": "test-secret",
        "flowershop.stock-reservations.expiry-enabled": "false",
        "flowershop.monitoring.enabled": "true",
        "flowershop.monitoring.username": "slo-test", "flowershop.monitoring.password": metrics_password,
        "server.address": "127.0.0.1", "server.port": "0",
        "management.endpoints.web.exposure.include": "health,prometheus",
        "management.metrics.tags.application": "product-service",
        "management.metrics.distribution.percentiles-histogram.http.server.requests": "true",
        "spring.web.error.include-message": "never", "spring.web.error.include-stacktrace": "never",
        "spring.web.error.include-binding-errors": "never",
    }
    config.write_text("\n".join(f"{key}={value}" for key, value in properties.items()) + "\n")
    config.chmod(0o600)
    # Do not inherit Config Server, Kafka, Cloudinary or other shared credentials.
    env = {key: value for key, value in os.environ.items()
           if key in {"PATH", "HOME", "JAVA_HOME", "LANG", "LC_ALL", "TMPDIR", "SystemRoot"}}
    logfile = directory / "product.log"
    with logfile.open("w") as output:
        process = subprocess.Popen([
            "java", "-jar", str(ROOT / "product-service/build/libs/app.jar"),
            "--spring.profiles.active=test", f"--spring.config.additional-location={config.as_uri()}",
        ], stdout=output, stderr=subprocess.STDOUT, env=env)
    stack.callback(stop_java, process)
    deadline = time.monotonic() + 100
    while time.monotonic() < deadline:
        text = logfile.read_text(errors="replace")
        port = re.search(r"Tomcat started on port (\d+)", text)
        if port and re.search(r"Started \w+Application in ", text):
            return int(port.group(1))
        if process.poll() is not None:
            break
        time.sleep(0.25)
    raise RuntimeError("ProductService startup failed:\n" + logfile.read_text(errors="replace")[-5000:])


def sql(container, statement):
    return docker("exec", container, "psql", "-X", "-v", "ON_ERROR_STOP=1",
                  "-U", "slo_catalogue", "-d", "slo_catalogue", "-c", statement)


def run():
    jar = ROOT / "product-service/build/libs/app.jar"
    if not jar.is_file():
        raise FileNotFoundError("Build ProductService first: (cd product-service && sh ./gradlew bootJar)")
    with tempfile.TemporaryDirectory(prefix="flowershop-slo-") as temporary, ExitStack() as stack:
        directory = Path(temporary)
        container, db_port, db_password = start_database(stack, directory)
        metrics_password = secrets.token_hex(24)
        port = start_product(stack, directory, db_port, db_password, metrics_password)
        auth = "Basic " + base64.b64encode(("slo-test:" + metrics_password).encode()).decode()
        require_status(port, "/actuator/prometheus", 401)
        require_status(port, "/vats", 401)
        require_status(port, "/products?size=5", 200)  # Establish the counter baseline.
        before = counters(port, auth)
        for _ in range(10):
            require_status(port, "/products?size=5", 200)
        # Only this newly-created, randomly-published test container is targeted.
        sql(container, "ALTER TABLE languages RENAME TO languages_slo_fault")
        try:
            failure_status, _ = request(port, "/products?size=5")
        finally:
            sql(container, "ALTER TABLE languages_slo_fault RENAME TO languages")
        require_status(port, "/products?size=5", 200)
        after = counters(port, auth)
        if not 500 <= failure_status <= 599:
            raise AssertionError(
                f"Controlled database error returned HTTP {failure_status}, expected 5xx. "
                "If 401/403, inspect security of ERROR dispatch; do not count this as a successful SLO test. "
                "The temporary database was repaired and the catalogue returned HTTP 200 afterwards.")
        delta = {status: after.get(status, 0) - before.get(status, 0)
                 for status in after.keys() | before.keys()}
        total = sum(delta.values())
        errors = sum(value for status, value in delta.items() if status.startswith("5"))
        if not (math.isclose(total, 12) and math.isclose(errors, 1) and math.isclose(delta.get("200", 0), 11)):
            raise AssertionError(f"Unexpected counter changes for GET /products: {delta}")
        result = {
            "http_successes": 11, "http_controlled_error_status": failure_status,
            "observed_requests": total, "observed_5xx": errors,
            "sli_percent": 100 * (1 - errors / total), "slo_percent": 99,
            "allowed_error_budget_requests": 0.01 * total,
            "consumed_error_budget_percent": 100 * errors / (0.01 * total),
            "remaining_error_budget_requests": 0.01 * total - errors,
            "metrics_without_credentials": 401, "business_without_token": 401,
            "scope": "local isolated run; raw counter deltas, not a seven-day observation",
        }
        print(json.dumps(result, indent=2))
    print("PASS: real HTTP responses, protected metrics and raw counter deltas verified; temporary resources removed.")


if __name__ == "__main__":
    run()
