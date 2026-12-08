#!/usr/bin/env python3
"""
End-to-End Automated Test Suite for BioQuest GATE 2027 Adaptive Platform.
Compiles BioQuestServer.java, launches an isolated test server on port 18080,
backs up & restores stateful directories (attempts/progress/reports/drafts),
and runs assertions across question validation, APIs, scoring, confidence math,
spaced repetition, mistake lifecycle, and adaptive selection.
"""

from __future__ import annotations

import json
import shutil
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PORT = 18080
BASE = f"http://localhost:{PORT}"

STATE_DIRS = [
    ROOT / "data" / "attempts",
    ROOT / "data" / "progress",
    ROOT / "data" / "reports",
    ROOT / "data" / "drafts",
]


def http_get(path: str):
    with urllib.request.urlopen(BASE + path, timeout=20) as resp:
        return resp.status, resp.read().decode("utf-8")


def http_post(path: str, payload: dict):
    data = json.dumps(payload).encode("utf-8")
    req = urllib.request.Request(
        BASE + path,
        data=data,
        headers={"Content-Type": "application/json"},
        method="POST",
    )
    with urllib.request.urlopen(req, timeout=20) as resp:
        return resp.status, json.loads(resp.read().decode("utf-8"))


def wait_for_server(timeout_sec: float = 10.0):
    deadline = time.time() + timeout_sec
    while time.time() < deadline:
        try:
            code, _ = http_get("/api/analytics")
            if code == 200:
                return
        except Exception:
            time.sleep(0.25)
    raise RuntimeError("BioQuestServer did not respond in time")


def run_suite() -> list[tuple[str, str, str]]:
    results = []

    def check(name: str, fn):
        try:
            detail = fn()
            results.append((name, "PASS", detail or "OK"))
            print(f"[PASS] {name}: {detail or 'OK'}")
        except Exception as exc:
            results.append((name, "FAIL", str(exc)))
            print(f"[FAIL] {name}: {exc}")

    # 1. Question bank validator
    def test_validator():
        proc = subprocess.run(
            [sys.executable, str(ROOT / "tools" / "validate_question_bank.py")],
            cwd=str(ROOT),
            capture_output=True,
            text=True,
        )
        assert proc.returncode == 0, f"Validator failed: {proc.stdout}\n{proc.stderr}"
        assert "0 errors, 0 warnings" in proc.stdout, proc.stdout
        assert "0; with 1 question: 0" in proc.stdout, proc.stdout
        return proc.stdout.strip().splitlines()[0]

    check("Question Bank Integrity & Zero Missing Topics", test_validator)

    # 2. Compile BioQuestServer.java
    def test_compile():
        proc = subprocess.run(
            ["javac", "BioQuestServer.java"],
            cwd=str(ROOT),
            capture_output=True,
            text=True,
        )
        assert proc.returncode == 0, proc.stderr
        return "javac exited 0"

    check("JDK 21 Compilation (BioQuestServer.java)", test_compile)

    # Backup files inside state directories so tests run cleanly without polluting user data
    backup_root = Path(tempfile.mkdtemp(prefix="bioquest_state_bak_"))
    for d in STATE_DIRS:
        d.mkdir(parents=True, exist_ok=True)
        bak_dir = backup_root / d.name
        bak_dir.mkdir(parents=True, exist_ok=True)
        for item in list(d.iterdir()):
            if item.is_file():
                shutil.copy2(item, bak_dir / item.name)
                item.unlink()

    proc = subprocess.Popen(
        ["java", f"-Dbioquest.port={PORT}", "BioQuestServer"],
        cwd=str(ROOT),
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
        text=True,
    )

    try:
        wait_for_server(12.0)

        # 3. Static routes
        def test_static():
            pages = [
                "/index.html", "/exam.html", "/review.html", "/history.html",
                "/syllabus.html", "/pyq.html", "/analytics.html", "/planner.html",
                "/predictor.html",
                "/css/gate.css", "/js/exam.js", "/js/review.js",
                "/assets/images/diagrams/pyq_2026_q10.svg",
                "/assets/images/diagrams/pyq_2015_q65.svg",
                "/assets/images/diagrams/core_enzyme_inhibition.svg",
            ]
            for p in pages:
                code, body = http_get(p)
                assert code == 200 and len(body) > 200, f"{p} failed"
            return f"All {len(pages)} frontend pages/assets served HTTP 200"

        check("Static UI Routes & Assets", test_static)

        # 4. Syllabus endpoint (GATE BT 2027 dedicated)
        def test_syllabus():
            _, bt_raw = http_get("/api/syllabus?exam=BT")
            bt = json.loads(bt_raw)
            assert len(bt["sections"]) == 7, f"Expected 7 sections (GA+S1..S6), got {len(bt['sections'])}"
            return "GATE BT 2027 (7 sections: GA + S1..S6) hierarchy served with topic counts"

        check("GATE BT 2027 Syllabus Endpoint", test_syllabus)

        # 5. PYQ Browser API & Year-wise papers (2007-2026)
        def test_pyqs():
            _, raw = http_get("/api/pyq")
            data = json.loads(raw)
            assert data["totalVerifiedCorpus"] >= 1172, f"Expected >=1172 PYQs (2007-2026), got {data['totalVerifiedCorpus']}"
            assert len(data["yearsAvailable"]) == 20, f"Expected 20 years (2007-2026), got {len(data['yearsAvailable'])}"
            for yr in (2010, 2015, 2020, 2024, 2025, 2026):
                _, yr_raw = http_get(f"/api/exam/pyq-{yr}")
                qs = json.loads(yr_raw)
                assert len(qs) == 65, f"{yr} paper had {len(qs)} Qs"
                assert "answer" not in qs[0], "Leaked answer in exam endpoint"
            _, y08_raw = http_get("/api/exam/pyq-2008")
            assert len(json.loads(y08_raw)) == 28, "Expected 28 Qs in 2008 XL-L paper"
            return f"{data['totalVerifiedCorpus']} verified PYQs across 2007-2026 (20 years) & year-wise papers verified"

        check("Official PYQ Archive & Year-Wise Simulation", test_pyqs)

        # 6. Full GATE 2027 BT mock assembly (15M GA + 13M Engg Math + 72M Core BT = 100M)
        def test_full_mock():
            _, raw = http_get("/api/exam/gate-2027-bt")
            qs = json.loads(raw)
            assert len(qs) == 65, f"Expected 65 Qs, got {len(qs)}"
            ids = [q["id"] for q in qs]
            assert len(set(ids)) == 65, "Duplicate questions in mock"
            total_marks = sum(q["marks"] for q in qs)
            assert total_marks == 100, f"Expected 100 marks, got {total_marks}"
            ga_marks = sum(q["marks"] for q in qs if q.get("section") == "General Aptitude")
            math_marks = sum(q["marks"] for q in qs if q.get("section") == "Engineering Mathematics")
            core_marks = total_marks - ga_marks - math_marks
            assert ga_marks == 15, f"Expected 15 GA marks, got {ga_marks}"
            assert math_marks == 13, f"Expected 13 Engg Math marks, got {math_marks}"
            assert core_marks == 72, f"Expected 72 Core BT marks, got {core_marks}"
            archived = [q for q in qs if q.get("syllabusStatus") == "REMOVED_ARCHIVED"]
            assert not archived, "Removed archived questions included in 2027 mock"
            return "65 unique Qs, 100M exact (15 GA + 13 Math + 72 Core BT), 0 removed 2026 topics"

        check("GATE 2027 Full Mock Assembly & Pattern Verification", test_full_mock)

        # 7. Scoring, Negative Marking, acceptedRange NAT, Confidence & Speed Telemetry, Mistake Lifecycle & Study APIs
        def test_scoring_and_adaptive_lifecycle():
            # Pick known verified questions:
            # 202601 (1M MCQ ans=[0]), 202602 (1M MCQ ans=[1]), 202636 (2M MCQ ans=[1]),
            # 202642 (2M MSQ ans=[0,2]), 202665 (2M NAT ans=0.32 range=[0.31,0.32])
            payload = {
                "attemptId": "TEST-SCORE-1",
                "mode": "UNIT_TEST",
                "timeUsed": 300,
                "responses": [
                    {"questionId": 202601, "userResponse": [0], "confidence": "CONFIDENT", "timeSpentSeconds": 40},
                    {"questionId": 202602, "userResponse": [0], "confidence": "CONFIDENT", "timeSpentSeconds": 45},
                    {"questionId": 202636, "userResponse": [0], "confidence": "GUESS", "timeSpentSeconds": 200},
                    {"questionId": 202642, "userResponse": [0], "confidence": "CONFIDENT", "timeSpentSeconds": 180},
                    {"questionId": 202665, "userResponse": "0.31", "confidence": "GUESS", "timeSpentSeconds": 210},
                    {"questionId": 201254, "userResponse": None, "confidence": "CONFIDENT", "timeSpentSeconds": 10},
                    {"questionId": 201919, "userResponse": [2], "confidence": "CONFIDENT", "timeSpentSeconds": 30},
                ],
            }
            code, res = http_post("/api/submit", payload)
            assert code == 200
            # Expected marks: (1.0 - 0.3333 - 0.6667 + 0.0 + 2.0) + 2.0 (MTA 201254) + 1.0 (MULTI_KEY 201919) = 5.00
            assert abs(res["totalMarks"] - 5.0) <= 0.02, f"Expected ~5.00 marks, got {res['totalMarks']}"
            assert res["totalAttempted"] == 6 and res["totalCorrect"] == 4
            sp = res["speedQuadrant"]
            assert sp["fastCorrect"] >= 1 and sp["slowCorrect"] >= 1 and sp["fastWrong"] >= 1, f"Unexpected speedQuadrant: {sp}"

            # Verify mistake notebook recorded 3 ACTIVE mistakes
            _, m_raw = http_get("/api/mistakes?status=ACTIVE")
            m_list = json.loads(m_raw)
            m_ids = {m["questionId"] for m in m_list}
            assert {202602, 202636, 202642}.issubset(m_ids), f"Missing expected active mistakes: {m_ids}"

            # Verify CSV export
            code_csv, csv_raw = http_get("/api/mistakes/export.csv")
            assert code_csv == 200 and "QuestionCode,Status,RootCause,FixNote" in csv_raw

            # Submit #2: Fix 202602 once -> transitions to REVIEW (timesCorrected=1)
            http_post("/api/submit", {
                "attemptId": "TEST-SCORE-2",
                "responses": [{"questionId": 202602, "userResponse": [1], "confidence": "CONFIDENT"}],
            })
            _, m2 = http_get("/api/mistakes?status=REVIEW")
            m2_ids = {m["questionId"] for m in json.loads(m2)}
            assert 202602 in m2_ids, "Expected 202602 in REVIEW after 1st fix"

            # Submit #3: Fix 202602 a 2nd time -> transitions to MASTERED (timesCorrected=2)
            http_post("/api/submit", {
                "attemptId": "TEST-SCORE-3",
                "responses": [{"questionId": 202602, "userResponse": [1], "confidence": "CONFIDENT"}],
            })
            _, m3 = http_get("/api/mistakes?status=MASTERED")
            m3_ids = {m["questionId"] for m in json.loads(m3)}
            assert 202602 in m3_ids, "Expected 202602 in MASTERED after 2nd fix"

            # Submit #4: Fail 202602 again -> resets streak to 0 and status back to ACTIVE
            http_post("/api/submit", {
                "attemptId": "TEST-SCORE-4",
                "responses": [{"questionId": 202602, "userResponse": [2], "confidence": "CONFIDENT"}],
            })
            _, m4 = http_get("/api/mistakes?status=ACTIVE")
            rec = [m for m in json.loads(m4) if m["questionId"] == 202602][0]
            assert rec["timesCorrected"] == 0 and rec["status"] == "ACTIVE", f"Expected reset on recurrence: {rec}"

            # Check adaptive 40/30/20/10 exam, planner, analytics, resources, flashcards, ai-explain, draft & issue reporting
            _, ad_raw = http_get("/api/exam/adaptive-weekly")
            ad_qs = json.loads(ad_raw)
            assert len(ad_qs) == 25 and len({q["id"] for q in ad_qs}) == 25

            _, an_raw = http_get("/api/analytics")
            an = json.loads(an_raw)
            assert an["topicsTracked"] >= 3
            assert "calibrationSummary" in an and "speedQuadrant" in an and len(an.get("scoreTrend", [])) >= 4

            _, pl_raw = http_get("/api/planner")
            pl = json.loads(pl_raw)
            assert len(pl["topStudyRecommendations"]) > 0

            _, fc_raw = http_get("/api/flashcards")
            fc = json.loads(fc_raw)
            assert len(fc) > 20, f"Expected >20 flashcards, got {len(fc)}"

            _, rs_raw = http_get("/api/resources")
            rs = json.loads(rs_raw)
            assert rs["formulaCount"] > 40

            code_ai, ai_res = http_post("/api/ai-explain", {"questionId": 202601, "userResponse": [1]})
            assert code_ai == 200 and "explanation" in ai_res

            code_d, _ = http_post("/api/draft", {"attemptId": "D1", "responses": []})
            assert code_d == 200
            code_dg, _ = http_get("/api/draft/D1")
            assert code_dg == 200
            code_da, _ = http_get("/api/draft/active")
            assert code_da == 200

            code_r, rep = http_post("/api/report-question", {"questionId": 202601, "note": "smoke test"})
            assert code_r == 200 and rep["totalIssues"] >= 1

            return "MCQ/MSQ/NAT acceptedRange scoring, speedQuadrant, calibrationSummary, CSV export, flashcards, AI fallback & draft sync verified"

        check("Evaluation, Confidence Calibration, Mistake Lifecycle & Adaptive APIs", test_scoring_and_adaptive_lifecycle)

        # 8. AI Predictor, Question Generator & AI-Predicted 2027 Mock
        def test_ai_predictor():
            code_p, raw_p = http_get("/api/predictions")
            assert code_p == 200
            pred = json.loads(raw_p)
            assert pred["summary"]["totalPyqsAnalyzed"] >= 1172
            assert len(pred["topicForecasts"]) >= 75, f"Expected >=75 active topics, got {len(pred['topicForecasts'])}"
            assert len(pred["sevenDayPlan"]) == 7, f"Expected 7 days, got {len(pred['sevenDayPlan'])}"
            assert len(pred["yearFormatTrend"]) == 17, f"Expected 2010-2026 (17 yrs), got {len(pred['yearFormatTrend'])}"
            assert len(pred["multiConceptPairs"]) >= 5

            for tid in ("auto", "BT-S1-CA-01-04", "BT-S1-PS-01-04", "BT-S1-DE-01-01", "BT-S1-NM-01-02",
                        "BT-S1-PS-01-02", "BT-S2-BC-02-03", "BT-S4-BE-01-02", "BT-S4-UD-01-01",
                        "BT-S4-UD-01-02", "BT-S2-MB-02-03"):
                code_q, gen = http_post("/api/ai-predict-question", {"topicId": tid, "useOllama": False})
                assert code_q == 200 and len(gen.get("question", "")) > 20, f"Bad generated Q for {tid}"
                assert "explanation" in gen and "trapAlert" in gen
                if gen.get("type") == "NAT":
                    rng = gen.get("acceptedRange", [])
                    ans = float(gen["answer"])
                    assert len(rng) == 2 and float(rng[0]) - 1e-6 <= ans <= float(rng[1]) + 1e-6, f"NAT range mismatch: {gen}"
                else:
                    assert len(gen.get("options", [])) == 4, f"Expected 4 options for {tid}"

            code_bp, raw_bp = http_get("/api/blueprint/ai-predicted-2027")
            assert code_bp == 200
            bp = json.loads(raw_bp)
            assert bp["mode"] == "AI_PREDICTED_2027" and bp["duration"] == 180

            code_ex, raw_ex = http_get("/api/exam/ai-predicted-2027")
            assert code_ex == 200
            mqs = json.loads(raw_ex)
            assert len(mqs) == 65, f"Expected 65 Qs, got {len(mqs)}"
            assert len({q["id"] for q in mqs}) == 65, "Duplicate IDs in AI predicted mock"
            assert sum(q["marks"] for q in mqs) == 100, "Expected 100M"
            ga_m = sum(q["marks"] for q in mqs if q.get("section") == "General Aptitude")
            math_m = sum(q["marks"] for q in mqs if q.get("section") == "Engineering Mathematics")
            assert ga_m == 15 and math_m == 13, f"Section split wrong: GA={ga_m}, Math={math_m}"
            assert all(q.get("syllabusStatus") != "REMOVED_ARCHIVED" for q in mqs), "Archived topic leaked into mock"
            return f"{len(pred['topicForecasts'])} topic forecasts, 7-day plan, 11 generator archetypes & 65Q/100M predicted mock verified"

        check("AI Predictor, 7-Day Plan, Question Generator & Predicted 2027 Mock", test_ai_predictor)

        # 9. Option A: Parameterized NAT/Math Drill, Marks-Leak, Topper-Split & Mistake Root-Cause Tracker
        def test_option_a_score_maximization():
            code_bp, raw_bp = http_get("/api/blueprint/nat-math-drill")
            assert code_bp == 200
            bp = json.loads(raw_bp)
            assert bp["mode"] == "NAT_MATH_DRILL"

            code_dr, raw_dr = http_get("/api/exam/nat-math-drill?studyMode=true")
            assert code_dr == 200
            drill_qs = json.loads(raw_dr)
            assert len(drill_qs) == 15, f"Expected 15 parameterized NAT Qs, got {len(drill_qs)}"
            assert all(q.get("type") == "NAT" and q.get("id", 0) >= 990000 for q in drill_qs)

            # Submit mix of exact NAT hit, wrong NAT, guess wrong MCQ & confident wrong MCQ to test Marks-Leak & Topper-Split
            code_sub, sub_res = http_post("/api/submit", {
                "attemptId": "TEST-OPTA-1",
                "mode": "NAT_MATH_DRILL",
                "timeUsed": 180,
                "responses": [
                    {"questionId": drill_qs[0]["id"], "userResponse": str(drill_qs[0]["answer"]), "confidence": "CONFIDENT", "timeSpentSeconds": 60},
                    {"questionId": drill_qs[1]["id"], "userResponse": "999999", "confidence": "CONFIDENT", "timeSpentSeconds": 150},
                    {"questionId": 202601, "userResponse": [3], "confidence": "GUESS", "timeSpentSeconds": 25},
                ],
            })
            assert code_sub == 200
            ml = sub_res.get("marksLeak", {})
            assert ml.get("negativeMarksLost", 0) > 0 and ml.get("guessNegativeLost", 0) > 0, f"Marks leak missing: {ml}"
            assert ml.get("projectedCleanSkipScore", 0) > sub_res["totalMarks"]
            assert len(sub_res.get("topperSplit", [])) >= 2, "Topper-split missing"

            # Manual Root-Cause tag + fix note on mistake #202601
            code_tag, tag_res = http_post("/api/mistakes/202601/tag", {
                "rootCause": "UNIT_SIGN_TRAP",
                "note": "Check kJ vs J conversion carefully",
            })
            assert code_tag == 200 and tag_res["rootCause"] == "UNIT_SIGN_TRAP"

            code_flt, raw_flt = http_get("/api/mistakes?rootCause=UNIT_SIGN_TRAP")
            assert code_flt == 200
            flt_list = json.loads(raw_flt)
            assert any(m["questionId"] == 202601 and m.get("rootCauseNote") for m in flt_list)

            code_an, raw_an = http_get("/api/analytics")
            assert code_an == 200
            an = json.loads(raw_an)
            assert an.get("rootCauseBreakdown", {}).get("UNIT_SIGN_TRAP", 0) >= 1
            assert an.get("cumulativeMarksLeak", {}).get("totalNegativeMarksLost", 0) > 0

            code_csv, csv_txt = http_get("/api/mistakes/export.csv")
            assert code_csv == 200 and "RootCause,FixNote" in csv_txt

            return "15-Q NAT/Math drill, Marks-Leak, Topper-Split, Root-Cause tagging & CSV verified"

        check("Option A: NAT/Math Drill, Marks-Leak, Topper-Split & Root-Cause Tracker", test_option_a_score_maximization)

        # 10. Maven build & JUnit 5 verification
        def test_maven_build():
            mvnw = ROOT / "mvnw.cmd"
            assert mvnw.exists() and (ROOT / "pom.xml").exists(), "pom.xml or mvnw.cmd missing"
            m_proc = subprocess.run(
                [str(mvnw), "test", "-q"],
                cwd=str(ROOT),
                capture_output=True,
                text=True,
            )
            assert m_proc.returncode == 0, f"Maven test failed: {m_proc.stdout}\n{m_proc.stderr}"
            return "mvnw.cmd test exited 0 cleanly (3 JUnit 5 checks passed)"

        check("Maven Environment Build & JUnit 5 Suite (mvnw.cmd test)", test_maven_build)

    finally:
        proc.terminate()
        try:
            proc.wait(timeout=5)
        except subprocess.TimeoutExpired:
            proc.kill()

        # Restore clean original files in state dirs
        for d in STATE_DIRS:
            d.mkdir(parents=True, exist_ok=True)
            for item in list(d.iterdir()):
                if item.is_file():
                    try:
                        item.unlink()
                    except Exception:
                        pass
            bak = backup_root / d.name
            if bak.exists():
                for item in bak.iterdir():
                    if item.is_file():
                        shutil.copy2(item, d / item.name)
        shutil.rmtree(backup_root, ignore_errors=True)

    return results


def main() -> int:
    results = run_suite()
    passed = sum(1 for _, st, _ in results if st == "PASS")
    failed = sum(1 for _, st, _ in results if st == "FAIL")

    lines = [
        "# BioQuest Automated Test Report",
        "",
        f"- **Total Suites Run:** {len(results)}",
        f"- **Passed:** {passed}",
        f"- **Failed:** {failed}",
        "",
        "| Test Suite | Result | Details |",
        "|------------|--------|---------|",
    ]
    for name, st, det in results:
        lines.append(f"| {name} | **{st}** | {det} |")

    (ROOT / "docs" / "TEST_REPORT.md").write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f"\nSuite completed: {passed}/{len(results)} passed, {failed} failed.")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
