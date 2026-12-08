let allResults = [];

document.addEventListener('DOMContentLoaded', () => {
    const raw = localStorage.getItem('lastResult');
    if (!raw) {
        document.getElementById('reviewContainer').innerHTML =
            '<div class="instructions-box"><p>No exam result found yet. <a href="index.html">Start a test</a> to view your GATE scorecard.</p></div>';
        return;
    }

    const result = JSON.parse(raw);
    allResults = result.questionResults || [];

    document.getElementById('scName').textContent = result.candidateName || localStorage.getItem('userName') || 'Candidate';
    document.getElementById('scRoll').textContent = result.rollNo || localStorage.getItem('rollNo') || 'PRACTICE';
    document.getElementById('scorecardModule').textContent = result.blueprintName || 'GATE 2027 Biotechnology';

    const secUsed = result.timeUsed || 0;
    const mins = Math.floor(secUsed / 60);
    const secs = secUsed % 60;
    document.getElementById('scTime').textContent = `${mins}m ${secs}s`;

    renderSectionScorecard(allResults, result.totalMarks);
    renderTelemetrySummary(result);
    renderMarksLeakPanel(result);
    renderTopperSplitPanel(result);
    renderReview('all');
});

function renderMarksLeakPanel(result) {
    const box = document.getElementById('marksLeakPanel');
    if (!box) return;
    const ml = result.marksLeak;
    if (!ml) {
        box.innerHTML = '';
        return;
    }
    const recs = (ml.recommendations || []).map(r => `<li>${r}</li>`).join('');
    box.innerHTML = `
        <div style="border:1px solid #fecaca;border-left:4px solid #dc2626;border-radius:6px;padding:12px;background:#fff7f7;">
            <div style="display:flex;justify-content:space-between;align-items:center;flex-wrap:wrap;gap:8px;margin-bottom:8px;">
                <strong style="color:#991b1b;font-size:14px;">Marks-Leak &amp; Score Maximization Audit</strong>
                <span style="font-size:12px;color:#166534;background:#dcfce7;padding:3px 8px;border-radius:4px;font-weight:700;">
                    Clean-Skip Score: ${Number(ml.projectedCleanSkipScore || 0).toFixed(2)} | Recovery Potential: ${Number(ml.projectedRecoveryScore || 0).toFixed(2)}
                </span>
            </div>
            <div style="display:grid;grid-template-columns:repeat(auto-fit,minmax(160px,1fr));gap:10px;font-size:12.5px;margin-bottom:8px;">
                <div style="background:#fff;padding:8px;border:1px solid #fee2e2;border-radius:4px;">
                    <div style="color:#64748b;font-size:11px;">NEGATIVE MARKS LOST</div>
                    <strong style="color:#dc2626;font-size:16px;">-${Number(ml.negativeMarksLost || 0).toFixed(2)} M</strong>
                    <div style="font-size:11px;color:#475569;">From guesses: -${Number(ml.guessNegativeLost || 0).toFixed(2)} M</div>
                </div>
                <div style="background:#fff;padding:8px;border:1px solid #fee2e2;border-radius:4px;">
                    <div style="color:#64748b;font-size:11px;">ILLUSION SWING (CONFIDENT WRONG)</div>
                    <strong style="color:#b45309;font-size:16px;">${Number(ml.confidentMarksSwing || 0).toFixed(2)} M</strong>
                    <div style="font-size:11px;color:#475569;">Lost + negative penalty</div>
                </div>
                <div style="background:#fff;padding:8px;border:1px solid #fee2e2;border-radius:4px;">
                    <div style="color:#64748b;font-size:11px;">ZERO-NEGATIVE NAT/MSQ MISSED</div>
                    <strong style="color:#1b6cb5;font-size:16px;">${Number(ml.natMsqMissedMarks || 0).toFixed(1)} M</strong>
                    <div style="font-size:11px;color:#475569;">Skipped/wrong on 0-neg Qs</div>
                </div>
                <div style="background:#fff;padding:8px;border:1px solid #fee2e2;border-radius:4px;">
                    <div style="color:#64748b;font-size:11px;">SLOW WRONG TIME BURN</div>
                    <strong style="color:#7c2d12;font-size:16px;">${ml.slowWrongCount || 0} Qs</strong>
                    <div style="font-size:11px;color:#475569;">${Math.round((ml.timeWastedSecondsOnWrong || 0) / 60)}m wasted &gt; target</div>
                </div>
            </div>
            ${recs ? `<ul style="margin:6px 0 0 18px;font-size:12px;color:#334155;">${recs}</ul>` : ''}
        </div>
    `;
}

function renderTopperSplitPanel(result) {
    const box = document.getElementById('topperSplitPanel');
    if (!box) return;
    const rows = result.topperSplit || [];
    if (!rows.length) {
        box.innerHTML = '';
        return;
    }
    box.innerHTML = `
        <div style="border:1px solid #cbd5e1;border-radius:6px;padding:12px;background:#fff;">
            <strong style="font-size:14px;color:#1e293b;">Topper-Split Benchmark Comparison (vs AIR-1 / Top-100 Target Profile)</strong>
            <div style="overflow-x:auto;margin-top:8px;">
                <table class="gate-table" style="font-size:12.5px;">
                    <thead>
                        <tr>
                            <th>Category / Split</th>
                            <th>Your Marks</th>
                            <th>Your Accuracy vs Target</th>
                            <th>Avg Speed vs Target (s/Q)</th>
                            <th>Pace Verdict</th>
                        </tr>
                    </thead>
                    <tbody>
                        ${rows.map(r => {
                            const color = r.status === 'AIR-1 PACE' ? '#15803d' : (r.status === 'ON TRACK' ? '#b45309' : '#dc2626');
                            return `
                                <tr>
                                    <td><strong>${r.bucket}</strong> (${r.totalQuestions} Qs)</td>
                                    <td>${Number(r.marksEarned || 0).toFixed(2)} / ${Number(r.maxMarks || 0).toFixed(0)} (${r.userScorePct}% vs ${r.targetScorePct}%)</td>
                                    <td><strong>${r.userAccuracy}%</strong> <span style="color:#64748b;">(Target ${r.targetAccuracy}%)</span></td>
                                    <td><strong>${r.userAvgSec}s</strong> <span style="color:#64748b;">(Target &le; ${r.targetAvgSec}s)</span></td>
                                    <td><span style="font-weight:700;color:${color};">${r.status}</span></td>
                                </tr>
                            `;
                        }).join('')}
                    </tbody>
                </table>
            </div>
        </div>
    `;
}

function renderTelemetrySummary(result) {
    const box = document.getElementById('telemetrySummary');
    if (!box) return;
    const cal = result.calibration || {};
    const sq = result.speedQuadrant || {};
    const cTot = (cal.confidentCorrect || 0) + (cal.confidentWrong || 0);
    const illPct = cTot > 0 ? (((cal.confidentWrong || 0) / cTot) * 100).toFixed(1) : '0.0';
    box.innerHTML = `
        <div class="portal-card">
            <h3 style="margin-bottom:6px;">Confidence Calibration</h3>
            <div style="font-size:13px;">Confident: <strong>${cal.confidentCorrect || 0} Right</strong> / <strong style="color:#c9302c;">${cal.confidentWrong || 0} Wrong</strong></div>
            <div style="font-size:13px;">Guess: <strong>${cal.guessCorrect || 0} Right</strong> / <strong>${cal.guessWrong || 0} Wrong</strong></div>
            <div style="font-size:12px;margin-top:4px;color:#b45309;">Illusion of Competence: <strong>${illPct}%</strong></div>
        </div>
        <div class="portal-card">
            <h3 style="margin-bottom:6px;">Speed vs Accuracy Quadrant</h3>
            <div style="font-size:13px;">Fast &amp; Correct: <strong style="color:#2b7a2b;">${sq.fastCorrect || 0}</strong> | Slow &amp; Correct: <strong>${sq.slowCorrect || 0}</strong></div>
            <div style="font-size:13px;">Fast &amp; Wrong: <strong style="color:#c9302c;">${sq.fastWrong || 0}</strong> | Slow &amp; Wrong: <strong>${sq.slowWrong || 0}</strong></div>
            <div style="font-size:12px;margin-top:4px;color:#475569;">Normalized Score: <strong>${Number(result.normalizedPercent || 0).toFixed(1)}%</strong></div>
        </div>
    `;
}

function isAttempted(item) {
    const r = item.userResponse;
    if (r === null || r === undefined) return false;
    if (Array.isArray(r)) return r.length > 0;
    return String(r).trim() !== '';
}

function renderSectionScorecard(items, overallMarks) {
    const bySec = {};
    items.forEach(item => {
        const sec = (item.question && item.question.subject) || 'Biotechnology';
        if (!bySec[sec]) {
            bySec[sec] = { total: 0, attempted: 0, correct: 0, incorrect: 0, maxMarks: 0, marks: 0 };
        }
        const s = bySec[sec];
        s.total++;
        s.maxMarks += (item.question && item.question.marks) || 0;
        if (isAttempted(item)) {
            s.attempted++;
            if (item.correct) s.correct++;
            else s.incorrect++;
        }
        s.marks += item.marksAwarded || 0;
    });

    const tbody = document.getElementById('sectionScoreBody');
    tbody.innerHTML = '';

    let totQ = 0, totAtt = 0, totCor = 0, totInc = 0, totMax = 0;
    Object.entries(bySec).forEach(([sec, s]) => {
        totQ += s.total;
        totAtt += s.attempted;
        totCor += s.correct;
        totInc += s.incorrect;
        totMax += s.maxMarks;
        tbody.innerHTML += `
            <tr>
                <td><strong>${sec}</strong></td>
                <td>${s.total}</td>
                <td>${s.attempted}</td>
                <td>${s.correct}</td>
                <td>${s.incorrect}</td>
                <td>${s.maxMarks}</td>
                <td><strong>${s.marks.toFixed(2)}</strong></td>
            </tr>`;
    });

    const totalScore = typeof overallMarks === 'number' ? overallMarks : 0;
    const accuracy = totAtt > 0 ? ((totCor / totAtt) * 100).toFixed(1) : '0.0';
    tbody.innerHTML += `
        <tr style="background:#eef5fc;font-weight:bold;">
            <td>TOTAL (Accuracy: ${accuracy}%)</td>
            <td>${totQ}</td>
            <td>${totAtt}</td>
            <td>${totCor}</td>
            <td>${totInc}</td>
            <td>${totMax}</td>
            <td style="color:#1b6cb5;">${totalScore.toFixed(2)} / ${totMax}</td>
        </tr>`;
}

function formatAnswer(q, val) {
    if (val === null || val === undefined || (Array.isArray(val) && val.length === 0) || String(val).trim() === '') {
        return 'Not Attempted';
    }
    if (q.type === 'NAT') return String(val);
    const indices = Array.isArray(val) ? val : [val];
    return indices.map(idx => {
        const opt = q.options && q.options[idx] !== undefined ? q.options[idx] : idx;
        return `(${String.fromCharCode(65 + Number(idx))}) ${opt}`;
    }).join(', ');
}

function filterReview(mode) {
    renderReview(mode);
}

function renderReview(mode) {
    const container = document.getElementById('reviewContainer');
    container.innerHTML = '';

    allResults.forEach((item, idx) => {
        const attempted = isAttempted(item);
        const state = !attempted ? 'unattempted' : (item.correct ? 'correct' : 'incorrect');
        if (mode !== 'all' && state !== mode) return;

        const q = item.question;
        const rangeText = q.type === 'NAT' && Array.isArray(q.acceptedRange)
            ? ` (Accepted Official Range: ${q.acceptedRange[0]} to ${q.acceptedRange[1]})` : '';
        const formulasHtml = Array.isArray(q.formulas) && q.formulas.length
            ? `<div style="margin-top:6px;">${q.formulas.map(f => `<span class="formula-chip">${f}</span>`).join('')}</div>` : '';
        const refText = q.officialAnswerKeyReference
            ? `<div style="font-size:11px;color:#555;margin-top:4px;">Source Ref: ${q.officialAnswerKeyReference}</div>` : '';
        const imgHtml = q.imageUrl
            ? `<div style="margin:8px 0;"><img src="${q.imageUrl.startsWith('/') ? q.imageUrl : '/' + q.imageUrl}" alt="Diagram" style="max-width:100%;max-height:280px;border:1px solid #cbd5e1;border-radius:4px;background:#fff;padding:4px;"></div>` : '';
        const timeText = `Time: ${item.timeSpentSeconds || 0}s / ${q.estimatedTimeSeconds || 90}s`;
        const misconcHtml = (Array.isArray(q.misconceptions) && q.misconceptions.length)
            ? `<div style="font-size:12px;color:#9a3412;background:#fff7ed;padding:6px 8px;border-left:3px solid #f97316;margin-top:6px;"><strong>Common Traps:</strong> ${q.misconceptions.join(' | ')}</div>` : '';

        const rcOptions = ['CONCEPT_GAP','FORMULA_FORGOT','UNIT_SIGN_TRAP','SILLY_CALC_ERROR','GUESS_TRAP','TIME_PRESSURE'];
        const curRc = item.rootCause || 'CONCEPT_GAP';
        const curNote = (item.rootCauseNote || '').replace(/"/g, '&quot;');
        const rootCauseHtml = (state === 'incorrect') ? `
            <div style="margin-top:8px;padding:8px 10px;background:#fef2f2;border:1px solid #fecaca;border-radius:4px;font-size:12px;display:flex;gap:8px;flex-wrap:wrap;align-items:center;">
                <strong>Root Cause:</strong>
                <select id="rc-sel-${idx}" style="padding:3px 6px;border:1px solid #cbd5e1;">
                    ${rcOptions.map(opt => `<option value="${opt}" ${opt === curRc ? 'selected' : ''}>${opt}</option>`).join('')}
                </select>
                <input type="text" id="rc-note-${idx}" value="${curNote}" placeholder="1-line fix rule to prevent repeating this..." style="padding:3px 7px;border:1px solid #cbd5e1;flex:1;min-width:200px;">
                <button type="button" class="gate-btn" style="padding:3px 9px;font-size:11px;" onclick="saveRootCause(${q.id}, ${idx})">Save Tag</button>
                <span id="rc-saved-${idx}" style="color:#15803d;font-weight:700;"></span>
            </div>` : '';

        const div = document.createElement('div');
        div.className = `review-item ${state}`;
        div.innerHTML = `
            <div class="review-meta">
                <span>Q${idx + 1} • ${q.questionCode || ''} • ${q.section || q.subject || 'BT'} -> ${q.topic || ''} (${q.type}, ${q.marks}M)</span>
                <span>${timeText} | Confidence: ${item.confidence || 'CONFIDENT'} | Marks: ${(item.marksAwarded || 0).toFixed(2)}</span>
            </div>
            <div style="margin-bottom:8px;white-space:pre-wrap;">${q.question}</div>
            ${imgHtml}
            <div style="font-size:13px;"><strong>Your Answer:</strong> ${formatAnswer(q, item.userResponse)}</div>
            <div style="font-size:13px;color:#2b7a2b;"><strong>Correct Answer:</strong> ${formatAnswer(q, q.answer)}${rangeText}</div>
            ${formulasHtml}
            ${q.explanation ? `<div class="review-explanation"><strong>Explanation:</strong> ${q.explanation}</div>` : ''}
            ${misconcHtml}
            ${rootCauseHtml}
            <div style="margin-top:8px;">
                <button type="button" class="gate-btn gate-btn-grey" style="padding:3px 10px;font-size:11px;" onclick="askAiCoach(${q.id}, ${idx})">Ask AI Coach / Step Breakdown</button>
                <div id="ai-coach-${idx}" style="display:none;margin-top:6px;padding:8px 10px;background:#f0f9ff;border-left:3px solid #0284c7;font-size:12px;white-space:pre-wrap;"></div>
            </div>
            ${refText}
        `;
        container.appendChild(div);
    });
}

async function askAiCoach(qId, idx) {
    const out = document.getElementById(`ai-coach-${idx}`);
    if (!out) return;
    out.style.display = 'block';
    out.textContent = 'Analyzing solution step-by-step...';
    const item = allResults[idx];
    try {
        const res = await fetch('/api/ai-explain', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ questionId: qId, userResponse: item ? item.userResponse : null })
        });
        const data = await res.json();
        out.innerHTML = `<strong>Coach (${data.source || 'offline'}):</strong> ${data.explanation || 'No additional notes.'}`;
    } catch {
        out.textContent = 'Coach endpoint unavailable.';
    }
}

async function saveRootCause(qId, idx) {
    const sel = document.getElementById(`rc-sel-${idx}`);
    const noteEl = document.getElementById(`rc-note-${idx}`);
    const badge = document.getElementById(`rc-saved-${idx}`);
    if (!sel || !noteEl) return;
    try {
        const res = await fetch(`/api/mistakes/${qId}/tag`, {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ rootCause: sel.value, note: noteEl.value })
        });
        if (res.ok) {
            if (allResults[idx]) {
                allResults[idx].rootCause = sel.value;
                allResults[idx].rootCauseNote = noteEl.value;
                try {
                    const last = JSON.parse(localStorage.getItem('lastResult') || '{}');
                    if (Array.isArray(last.questionResults) && last.questionResults[idx]) {
                        last.questionResults[idx].rootCause = sel.value;
                        last.questionResults[idx].rootCauseNote = noteEl.value;
                        localStorage.setItem('lastResult', JSON.stringify(last));
                    }
                } catch {}
            }
            if (badge) badge.textContent = 'Saved ✓';
        } else if (badge) {
            badge.textContent = 'Error';
        }
    } catch {
        if (badge) badge.textContent = 'Network error';
    }
}
