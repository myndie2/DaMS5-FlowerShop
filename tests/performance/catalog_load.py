#!/usr/bin/env python3
"""Mesure bornée du catalogue public via une Gateway FlowerShop locale."""

import argparse
import asyncio
from collections import Counter, deque
from http.client import HTTPException, parse_headers
from io import BytesIO
import json
import math
from pathlib import Path
import re
import sys
from urllib.parse import urlsplit


MAX_RPS = 50
MAX_CONCURRENCY = 16
MAX_SECONDS = 300
MAX_RESPONSE_BYTES = 2_000_000
CATALOG_PATH = "/api/v1/catalog/products?page=0&size=20"


def target(value):
    match = re.fullmatch(r"http://(?:127\.0\.0\.1|\[::1\]):[0-9]{1,5}/?", value)
    if match:
        parsed = urlsplit(value)
        try:
            if parsed.port:
                return parsed
        except ValueError:
            pass
    raise argparse.ArgumentTypeError("utiliser http://127.0.0.1:PORT ou http://[::1]:PORT")


def bounded(value, lower, upper):
    number = float(value)
    if not math.isfinite(number) or not lower <= number <= upper:
        raise ValueError(f"{value!r} hors de [{lower}, {upper}]")
    return number


def stage(value):
    try:
        rate, seconds = value.split(":")
        return (bounded(rate, 0.1, MAX_RPS), bounded(seconds, 1, MAX_SECONDS))
    except ValueError as error:
        raise argparse.ArgumentTypeError(f"palier attendu DÉBIT:DURÉE (req/s:s) · {error}") from error


async def fetch(origin):
    # Connexion numérique directe, sans proxy ni suivi des redirections.
    reader, writer = await asyncio.open_connection(origin.hostname, origin.port)
    try:
        writer.write((
            f"GET {CATALOG_PATH} HTTP/1.1\r\nHost: {origin.netloc}\r\n"
            "Accept: application/json\r\nAccept-Language: fr\r\nConnection: close\r\n\r\n"
        ).encode("ascii"))
        await writer.drain()
        raw_headers = await reader.readuntil(b"\r\n\r\n")
        fields = raw_headers.split(b"\r\n", 1)[0].split()
        if len(fields) < 2 or fields[0] not in (b"HTTP/1.0", b"HTTP/1.1") or not re.fullmatch(rb"[1-5][0-9]{2}", fields[1]):
            raise ValueError("statut HTTP illisible")
        status = int(fields[1])
        if 300 <= status < 400:
            return "redirect"
        if status != 204:
            headers = parse_headers(BytesIO(raw_headers.split(b"\r\n", 1)[1]))
            await read_body(reader, headers)
        return str(status)
    finally:
        writer.close()


async def read_body(reader, headers):
    if headers.get("Transfer-Encoding", "").lower() == "chunked":
        received = 0
        while True:
            line = await reader.readuntil(b"\r\n")
            size = int(line.split(b";", 1)[0], 16)
            if not size:
                while await reader.readuntil(b"\r\n") != b"\r\n":
                    pass
                return
            received += size
            if size < 0 or received > MAX_RESPONSE_BYTES:
                raise ValueError("taille de réponse invalide")
            await reader.readexactly(size)
            if await reader.readexactly(2) != b"\r\n":
                raise ValueError("fin de bloc HTTP invalide")

    length = headers.get("Content-Length")
    if length is not None:
        size = int(length)
        if not 0 <= size <= MAX_RESPONSE_BYTES:
            raise ValueError("taille de réponse invalide")
        await reader.readexactly(size)
        return

    received = 0
    while chunk := await reader.read(65536):
        received += len(chunk)
        if received > MAX_RESPONSE_BYTES:
            raise ValueError("taille maximale de réponse dépassée")


async def sample(args):
    loop = asyncio.get_running_loop()
    start = loop.time()
    try:
        outcome = await asyncio.wait_for(fetch(args.target), timeout=args.timeout)
    except asyncio.TimeoutError:
        outcome = "timeout"
    except (OSError, EOFError, HTTPException, asyncio.LimitOverrunError, ValueError):
        outcome = "transport"
    return outcome, (loop.time() - start) * 1000


async def measure(args, kind, index, rate, duration, launches, samples):
    loop = asyncio.get_running_loop()
    start = loop.time()
    end = start + duration
    outcomes = Counter()
    measurements = []
    latencies = []
    pending = {}
    dropped = 0
    aborted = None

    def collect(done):
        for task in done:
            outcome, latency = task.result()
            measurements.append({"slot": pending.pop(task), "outcome": outcome, "latency_ms": latency})
            outcomes[outcome] += 1
            if outcome == "200":
                latencies.append(latency)

    slots = math.ceil(rate * duration)
    for slot in range(slots):
        due = start + slot / rate
        delay = due - loop.time()
        if delay > 0:
            await asyncio.sleep(delay)
        done = {task for task in pending if task.done()}
        collect(done)
        if outcomes["redirect"]:
            aborted = "redirection HTTP refusée"
            break
        now = loop.time()
        while launches and launches[0] <= now - 1:
            launches.popleft()
        if (now >= end or now >= due + 1 / rate or len(pending) >= args.concurrency
                or len(launches) >= MAX_RPS):
            dropped += 1
            continue
        launches.append(now)
        pending[asyncio.create_task(sample(args))] = slot
    if aborted is None:
        await asyncio.sleep(max(0, end - loop.time()))
    injection_seconds = loop.time() - start
    if pending:
        done, _ = await asyncio.wait(pending)
        collect(done)
    if outcomes["redirect"]:
        aborted = "redirection HTTP refusée"

    attempted = sum(outcomes.values())
    ok = outcomes["200"]
    p95 = sorted(latencies)[math.ceil(0.95 * ok) - 1] if ok else None
    achieved = ok / injection_seconds
    error_pct = (attempted - ok) * 100 / attempted if attempted else None
    thresholds = {
        "p95": p95 is not None and p95 <= args.max_p95_ms,
        "errors": error_pct is not None and error_pct <= args.max_error_pct,
        "throughput": ok >= slots * args.min_achieved_pct / 100,
    }
    result = {
        "stage": kind, "index": index, "requested_rps": rate,
        "configured_seconds": duration, "injection_seconds": injection_seconds,
        "wall_seconds": loop.time() - start, "attempts": attempted,
        "planned_slots": slots, "dropped_slots": dropped, "attempted_rps": attempted / injection_seconds,
        "successful_rps": achieved, "p95_http_200_ms": p95, "error_pct": error_pct,
        "http_429": outcomes["429"], "http_5xx": sum(n for code, n in outcomes.items() if code.isdigit() and code.startswith("5")),
        "timeouts": outcomes["timeout"], "transport_errors": outcomes["transport"],
        "counts": dict(sorted(outcomes.items())), "abort_reason": aborted,
        "threshold_results": thresholds if kind == "measurement" else None,
        "passed": all(thresholds.values()) and not aborted if kind == "measurement" else None,
    }
    if samples is not None:
        for measurement in sorted(measurements, key=lambda item: item["slot"]):
            samples.write(json.dumps({"stage": kind, "index": index, **measurement}) + "\n")
        samples.flush()
    print(json.dumps(result, ensure_ascii=False), flush=True)
    return result


async def run(args, samples=None):
    launches = deque()
    print(json.dumps({
        "profile": args.profile, "target": args.target.geturl(), "path": CATALOG_PATH,
        "concurrency": args.concurrency, "timeout_seconds": args.timeout,
        "samples": str(args.samples) if args.samples else None,
        "warmup": args.warmup, "stages": args.stage, "max_p95_ms": args.max_p95_ms,
        "max_error_pct": args.max_error_pct, "min_achieved_pct": args.min_achieved_pct,
    }), flush=True)
    if args.warmup:
        warmup = await measure(args, "warmup", 0, *args.warmup, launches, samples)
        if warmup["abort_reason"] or warmup["counts"].get("200", 0) == 0:
            print(json.dumps({"passed": False, "reason": "échauffement sans succès ou redirection"}))
            return 1
    results = []
    for index, (rate, duration) in enumerate(args.stage, start=1):
        result = await measure(args, "measurement", index, rate, duration, launches, samples)
        results.append(result)
        if result["abort_reason"] or (args.profile == "capacity" and not result["passed"]):
            break
    passed = len(results) == len(args.stage) and all(result["passed"] for result in results)
    passed_rates = [result["requested_rps"] for result in results if result["passed"]]
    failed_rates = [result["requested_rps"] for result in results if not result["passed"]]
    print(json.dumps({
        "profile": args.profile, "passed": passed, "stages_run": len(results),
        "last_passing_rps": passed_rates[-1] if passed_rates else None,
        "first_failing_rps": failed_rates[0] if failed_rates else None,
    }), flush=True)
    return int(not passed)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--target", required=True, type=target)
    parser.add_argument("--profile", required=True, choices=("baseline", "target", "capacity"))
    parser.add_argument("--stage", required=True, action="append", type=stage, metavar="RPS:SECONDS")
    parser.add_argument("--warmup", type=stage, metavar="RPS:SECONDS")
    parser.add_argument("--concurrency", required=True, type=int)
    parser.add_argument("--timeout", required=True, type=float, help="délai maximal par requête, en secondes")
    parser.add_argument("--max-p95-ms", required=True, type=float)
    parser.add_argument("--max-error-pct", required=True, type=float)
    parser.add_argument("--min-achieved-pct", required=True, type=float, help="part minimale du débit demandé atteinte en HTTP 200")
    parser.add_argument("--samples", type=Path, help="nouveau fichier JSONL d’échantillons bruts")
    args = parser.parse_args()
    try:
        bounded(args.concurrency, 1, MAX_CONCURRENCY)
        bounded(args.timeout, 0.1, 10)
        bounded(args.max_p95_ms, 1, args.timeout * 1000)
        bounded(args.max_error_pct, 0, 100)
        bounded(args.min_achieved_pct, 1, 100)
    except ValueError as error:
        parser.error(str(error))
    if sum(duration + args.timeout for _, duration in args.stage + ([args.warmup] if args.warmup else [])) > MAX_SECONDS:
        parser.error(f"durée totale, drainage inclus, limitée à {MAX_SECONDS} secondes")
    if args.profile == "baseline" and (args.warmup is None or args.stage[0][0] > 5 or args.warmup[0] > args.stage[0][0]):
        parser.error("baseline exige un échauffement au plus au débit mesuré, lui-même limité à 5 req/s")
    if args.profile == "capacity":
        if len(args.stage) < 2 or any(a[0] >= b[0] for a, b in zip(args.stage, args.stage[1:])):
            parser.error("capacity exige au moins deux paliers de débit strictement croissant")
    elif len(args.stage) != 1:
        parser.error("un seul palier attendu pour baseline ou target")
    if args.samples is None:
        return asyncio.run(run(args))
    try:
        with args.samples.open("x", encoding="utf-8") as samples:
            return asyncio.run(run(args, samples))
    except OSError as error:
        parser.error(f"sortie d’échantillons indisponible · {error}")


if __name__ == "__main__":
    try:
        sys.exit(main())
    except KeyboardInterrupt:
        sys.exit(130)
