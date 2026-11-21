"""Verify the public catalogue route using the real Gateway and ProductService."""

import http.client
import json
import re
import subprocess
import tempfile
import time
from contextlib import ExitStack
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
POSTGRES_IMAGE = "postgres:17.6"
PRODUCT = ROOT / "product-service"
GATEWAY = ROOT / "api-gateway"


def docker(*args):
    return subprocess.check_output(["docker", *args], text=True, timeout=30).strip()


def stop_process(process):
    if process.poll() is None:
        process.terminate()
        try:
            process.wait(timeout=15)
        except subprocess.TimeoutExpired:
            process.kill()
            process.wait(timeout=5)


def start_service(stack, module, logs, server, test_config, *settings):
    jar = module / "build/libs/app.jar"
    log_path = logs / f"{module.name}.log"
    configuration = (module / "src/test/resources" / test_config).as_uri()
    with log_path.open("w") as log:
        process = subprocess.Popen(
            ["java", "-jar", str(jar),
             "--spring.profiles.active=test",
             f"--spring.config.additional-location={configuration}",
             "--spring.cloud.config.enabled=false",
             "--spring.cloud.bus.enabled=false",
             "--flowershop.logs.enabled=false",
             "--server.address=127.0.0.1", "--server.port=0",
             "--management.server.port=-1", *settings],
            stdout=log, stderr=subprocess.STDOUT,
        )
    stack.callback(stop_process, process)

    deadline = time.monotonic() + 60
    while time.monotonic() < deadline:
        output = log_path.read_text(errors="replace")
        port = re.search(rf"{server} started on port (\d+)", output)
        if port and re.search(r"Started \w+Application in ", output):
            return int(port.group(1))
        if process.poll() is not None:
            break
        time.sleep(0.25)
    raise RuntimeError(f"{module.name} did not start:\n{log_path.read_text(errors='replace')[-6000:]}")


def start_postgres(stack):
    container = docker(
        "run", "--rm", "-d", "--pull=never", "-p", "127.0.0.1::5432",
        "-e", "POSTGRES_DB=catalogue_test", "-e", "POSTGRES_USER=catalogue_test",
        "-e", "POSTGRES_PASSWORD=system-test-only", POSTGRES_IMAGE,
    )
    stack.callback(docker, "stop", "-t", "5", container)

    deadline = time.monotonic() + 45
    while time.monotonic() < deadline:
        probe = subprocess.run(
            ["docker", "exec", container, "pg_isready", "-h", "127.0.0.1",
             "-U", "catalogue_test", "-d", "catalogue_test"],
            stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=5, check=False,
        )
        if probe.returncode == 0:
            return int(docker("port", container, "5432/tcp").rsplit(":", 1)[1])
        time.sleep(0.5)
    raise RuntimeError("PostgreSQL did not become ready")


def verify_catalogue(gateway_port):
    connection = http.client.HTTPConnection("127.0.0.1", gateway_port, timeout=10)
    try:
        connection.request("GET", "/api/v1/catalog/languages")
        response = connection.getresponse()
        body = response.read()
    finally:
        connection.close()
    if response.status != 200:
        raise AssertionError(f"Expected HTTP 200, got {response.status}: {body!r}")

    languages = json.loads(body)
    codes = [language["code"] for language in languages]
    if codes != ["en", "es", "fr", "it"]:
        raise AssertionError(f"Unexpected catalogue language codes: {codes!r}")
    print("PASS: Gateway routed the public catalogue request to ProductService")


def main():
    for module in (PRODUCT, GATEWAY):
        if not (module / "build/libs/app.jar").is_file():
            raise FileNotFoundError(f"Run sh ./gradlew bootJar from {module} first")

    with tempfile.TemporaryDirectory(prefix="flowershop-system-") as logs, ExitStack() as stack:
        postgres_port = start_postgres(stack)
        product_port = start_service(
            stack, PRODUCT, Path(logs), "Tomcat", "application-test.properties",
            f"--spring.datasource.url=jdbc:postgresql://127.0.0.1:{postgres_port}/catalogue_test",
            "--spring.datasource.username=catalogue_test",
            "--spring.datasource.password=system-test-only",
        )
        gateway_port = start_service(
            stack, GATEWAY, Path(logs), "Netty", "application-test.yml",
            f"--flowershop.services.product.url=http://127.0.0.1:{product_port}",
            "--flowershop.ratelimit.enabled=false",
        )
        verify_catalogue(gateway_port)


if __name__ == "__main__":
    main()
