const API_BASE = '/api';

let questions = [];
let sections = []; // [{ name, code, startIdx, endIdx }]
let currentQuestionIndex = 0;
let responses = {}; // idx -> { questionId, userResponse, bookmarked, visited }
let blueprint = null;
let timerInterval = null;
let timeLeft = 0;
let initialDuration = 0;
let zoomLevel = 17;
let questionEnterTs = Date.now();
let currentBlueprintId = 'gate-2027-bt';

let activeExamQuery = '';
let draftKey = '';

document.addEventListener('DOMContentLoaded', async () => {
    const userName = localStorage.getItem('userName') || 'BioQuest Candidate';
    const rollNo = localStorage.getItem('rollNo') || 'PRACTICE';
    const urlParams = new URLSearchParams(window.location.search);
    const blueprintName = urlParams.get('blueprint') || localStorage.getItem('currentBlueprint') || 'gate-2027-bt';
    currentBlueprintId = blueprintName;
    localStorage.setItem('currentBlueprint', blueprintName);
    activeExamQuery = window.location.search || `?blueprint=${encodeURIComponent(blueprintName)}`;
    draftKey = `bioquest_draft_${blueprintName}_${urlParams.get('topicId') || ''}`;

    const dateStr = new Date().toLocaleDateString('en-GB', { day: '2-digit', month: 'short', year: 'numeric' });
    document.getElementById('topRollNo').textContent = rollNo;
    document.getElementById('topCandName').textContent = userName;
    document.getElementById('topExamDate').textContent = dateStr;
    document.getElementById('profName').textContent = userName;
    document.getElementById('profRoll').textContent = rollNo;

    try {
        const bpRes = await fetch(`${API_BASE}/blueprint/${blueprintName}${window.location.search}`);
        if (bpRes.ok) {
            blueprint = await bpRes.json();
            initialDuration = (blueprint.duration || 180) * 60;
            timeLeft = initialDuration;
            document.getElementById('examNameSubtitle').textContent = blueprint.name;
            document.getElementById('profModule').textContent = blueprint.name;
            startTimer();
        }
    } catch (e) {
        console.error('Blueprint load failed', e);
    }

    try {
        const examRes = await fetch(`${API_BASE}/exam/${blueprintName}${window.location.search}`);
        questions = await examRes.json();
        if (!questions || questions.length === 0) {
            document.getElementById('questionText').textContent = 'No questions found for this mode/filter yet.';
            return;
        }

        let savedDraft = null;
        if (localStorage.getItem('resumeActiveServerDraft') === '1') {
            localStorage.removeItem('resumeActiveServerDraft');
            try {
                const dr = await fetch(`${API_BASE}/draft/active`);
                if (dr.ok) {
                    const sd = await dr.json();
                    if (sd && sd.responses && (!sd.blueprintId || sd.blueprintId === blueprintName)) savedDraft = sd;
                }
            } catch {}
        }
        if (!savedDraft) {
            const savedDraftRaw = localStorage.getItem(draftKey);
            if (savedDraftRaw) {
                try { savedDraft = JSON.parse(savedDraftRaw); } catch {}
            }
        }

        questions.forEach((q, i) => {
            const prev = savedDraft && savedDraft.responses && savedDraft.responses[q.id];
            responses[i] = {
                questionId: q.id,
                userResponse: prev ? prev.userResponse : null,
                bookmarked: prev ? !!prev.bookmarked : false,
                visited: i === 0 || (prev ? !!prev.visited : false),
                confidence: (prev && prev.confidence) || 'CONFIDENT',
                timeSpentSeconds: (prev && Number(prev.timeSpentSeconds)) || 0
            };
        });
        if (savedDraft && typeof savedDraft.timeLeft === 'number' && savedDraft.timeLeft > 30 && savedDraft.questionsCount === questions.length) {
            timeLeft = savedDraft.timeLeft;
        }
        questionEnterTs = Date.now();

        buildSections();
        buildSectionPalettes();
        showQuestion(0);
        setInterval(persistDraft, 15000);
    } catch (e) {
        console.error('Exam load failed', e);
        document.getElementById('questionText').textContent = 'Failed to load exam questions.';
    }
});

function getSectionCode(subject, section) {
    const s = ((section || '') + ' ' + (subject || '')).toLowerCase();
    if (s.includes('general aptitude') || s === 'ga') return 'GA';
    if (s.includes('engineering mathematics')) return 'S1-MATH';
    if (s.includes('general biology')) return 'S2-BIO';
    if (s.includes('genetics, cellular')) return 'S3-GCMB';
    if (s.includes('biological engineering')) return 'S4-BIOP';
    if (s.includes('plant, animal')) return 'S5-APPL';
    if (s.includes('recombinant dna')) return 'S6-TOOLS';
    return (subject || 'BT').split(' ').map(w => w[0]).join('').toUpperCase().slice(0, 6);
}

function buildSections() {
    sections = [];
    // Group into General Aptitude vs Technical Sections so palette stays clean & GATE-authentic
    const secBuckets = [];
    questions.forEach((q, idx) => {
        const label = (q.section || '').toLowerCase().includes('general aptitude')
            ? 'General Aptitude'
            : (blueprint && blueprint.mode && blueprint.mode.startsWith('PYQ') ? 'Biotechnology' : (q.section || q.subject || 'Biotechnology'));
        if (secBuckets.length === 0 || secBuckets[secBuckets.length - 1].name !== label) {
            secBuckets.push({
                name: label,
                code: getSectionCode(q.subject, label),
                startIdx: idx,
                endIdx: idx
            });
        } else {
            secBuckets[secBuckets.length - 1].endIdx = idx;
        }
    });
    // Ensure unique codes
    const seenCodes = {};
    secBuckets.forEach(s => {
        if (seenCodes[s.code]) {
            seenCodes[s.code]++;
            s.code = `${s.code}-${seenCodes[s.code]}`;
        } else {
            seenCodes[s.code] = 1;
        }
    });
    sections = secBuckets;

    const tabsEl = document.getElementById('inlineSectionTabs');
    tabsEl.innerHTML = '';
    sections.forEach(sec => {
        const btn = document.createElement('button');
        btn.className = 'sec-pill-btn';
        btn.id = `sec-tab-${sec.code}`;
        btn.textContent = `${sec.code} (${sec.endIdx - sec.startIdx + 1})`;
        btn.onclick = () => showQuestion(sec.startIdx);
        tabsEl.appendChild(btn);
    });
}

function buildSectionPalettes() {
    const container = document.getElementById('sectionPalettesContainer');
    container.innerHTML = '';

    sections.forEach(sec => {
        const header = document.createElement('div');
        header.className = 'section-group-header';
        header.id = `sec-header-${sec.code}`;
        header.innerHTML = `<span>${sec.code}</span><span>${sec.endIdx - sec.startIdx + 1} Qs</span>`;

        const grid = document.createElement('div');
        grid.className = 'palette-grid';
        grid.id = `sec-grid-${sec.code}`;

        header.onclick = () => {
            const isHidden = grid.style.display === 'none';
            grid.style.display = isHidden ? 'grid' : 'none';
        };

        for (let i = sec.startIdx; i <= sec.endIdx; i++) {
            const localNum = (i - sec.startIdx + 1).toString().padStart(2, '0');
            const btn = document.createElement('button');
            btn.className = 'pal-btn status-not_answered';
            btn.id = `pal-btn-${i}`;
            btn.textContent = localNum;
            btn.onclick = () => showQuestion(i);
            grid.appendChild(btn);
        }

        container.appendChild(header);
        container.appendChild(grid);
    });

    updateSummaryCounts();
}

function hasAnswer(resp) {
    if (resp.userResponse === null || resp.userResponse === undefined) return false;
    if (Array.isArray(resp.userResponse)) return resp.userResponse.length > 0;
    return String(resp.userResponse).trim() !== '';
}

function getStatusKey(resp) {
    const answered = hasAnswer(resp);
    if (answered && resp.bookmarked) return 'answered_bookmarked';
    if (answered && !resp.bookmarked) return 'answered';
    if (!answered && resp.bookmarked) return 'not_answered_bookmarked';
    return 'not_answered';
}

function updatePaletteButton(idx) {
    const btn = document.getElementById(`pal-btn-${idx}`);
    if (!btn) return;
    const status = getStatusKey(responses[idx]);
    btn.className = `pal-btn status-${status}` + (idx === currentQuestionIndex ? ' current-q' : '');
}

function updateSummaryCounts() {
    let answered = 0;
    let ansBookmarked = 0;
    let notAnsBookmarked = 0;
    let notAnswered = 0;

    questions.forEach((_, i) => {
        const key = getStatusKey(responses[i]);
        if (key === 'answered') answered++;
        else if (key === 'answered_bookmarked') ansBookmarked++;
        else if (key === 'not_answered_bookmarked') notAnsBookmarked++;
        else notAnswered++;
    });

    document.getElementById('countTotal').textContent = questions.length;
    document.getElementById('countAnswered').textContent = answered;
    document.getElementById('countAnsweredBookmarked').textContent = ansBookmarked;
    document.getElementById('countNotAnsweredBookmarked').textContent = notAnsBookmarked;
    document.getElementById('countNotAnswered').textContent = notAnswered;
}

function startTimer() {
    renderTimer();
    timerInterval = setInterval(() => {
        timeLeft--;
        if (timeLeft <= 0) {
            clearInterval(timerInterval);
            submitExam();
        } else {
            renderTimer();
        }
    }, 1000);
}

function renderTimer() {
    const hrs = Math.floor(timeLeft / 3600);
    const mins = Math.floor((timeLeft % 3600) / 60);
    const secs = timeLeft % 60;
    document.getElementById('timeRemaining').textContent =
        `${hrs.toString().padStart(2, '0')}:${mins.toString().padStart(2, '0')}:${secs.toString().padStart(2, '0')}`;
}

function accumulateCurrentQuestionTime() {
    if (responses[currentQuestionIndex] && questionEnterTs) {
        const elapsedSec = Math.max(0, Math.round((Date.now() - questionEnterTs) / 1000));
        responses[currentQuestionIndex].timeSpentSeconds = (responses[currentQuestionIndex].timeSpentSeconds || 0) + elapsedSec;
    }
    questionEnterTs = Date.now();
}

function showQuestion(index) {
    if (index < 0 || index >= questions.length) return;

    accumulateCurrentQuestionTime();
    const prevIdx = currentQuestionIndex;
    currentQuestionIndex = index;
    responses[index].visited = true;

    updatePaletteButton(prevIdx);
    updatePaletteButton(index);

    const q = questions[index];
    const sec = sections.find(s => index >= s.startIdx && index <= s.endIdx);
    const localNum = sec ? (index - sec.startIdx + 1) : (index + 1);

    document.getElementById('activeSectionLabel').textContent = sec ? sec.code : 'BT';
    sections.forEach(s => {
        const tab = document.getElementById(`sec-tab-${s.code}`);
        const hdr = document.getElementById(`sec-header-${s.code}`);
        if (tab) tab.classList.toggle('active', sec && s.code === sec.code);
        if (hdr) hdr.classList.toggle('active-sec', sec && s.code === sec.code);
    });

    document.getElementById('qNumber').textContent = localNum;
    const typeMap = {
        MCQ: 'Multiple Choice Question',
        MSQ: 'Multiple Select Question',
        NAT: 'Numerical Answer Question'
    };
    document.getElementById('qTypeLabel').textContent = typeMap[q.type] || q.type;
    document.getElementById('qMarks').textContent = q.marks;

    let negText = '0';
    if (q.type === 'MCQ') {
        negText = q.marks === 2 ? '2/3' : '1/3';
    }
    document.getElementById('qNegMarks').textContent = negText;
    document.getElementById('bookmarkCheckbox').checked = !!responses[index].bookmarked;
    const conf = responses[index].confidence || 'CONFIDENT';
    const confEl = document.getElementById('confConfident');
    const guessEl = document.getElementById('confGuess');
    if (confEl && guessEl) {
        confEl.checked = conf !== 'GUESS';
        guessEl.checked = conf === 'GUESS';
    }

    const qTextEl = document.getElementById('questionText');
    qTextEl.textContent = q.question;
    qTextEl.style.fontSize = `${zoomLevel}px`;

    const diagWrap = document.getElementById('questionDiagramWrap');
    const diagImg = document.getElementById('questionDiagramImg');
    if (diagWrap && diagImg) {
        if (q.imageUrl) {
            const src = q.imageUrl.startsWith('/') ? q.imageUrl : `/${q.imageUrl}`;
            diagImg.src = src;
            diagWrap.style.display = 'block';
        } else {
            diagImg.src = '';
            diagWrap.style.display = 'none';
        }
    }

    const optContainer = document.getElementById('optionsContainer');
    const natContainer = document.getElementById('natContainer');
    const natInput = document.getElementById('natInput');

    optContainer.innerHTML = '';

    if (q.type === 'NAT') {
        optContainer.style.display = 'none';
        natContainer.style.display = 'block';
        natInput.value = responses[index].userResponse !== null ? responses[index].userResponse : '';
    } else {
        optContainer.style.display = 'flex';
        natContainer.style.display = 'none';
        const inputType = q.type === 'MSQ' ? 'checkbox' : 'radio';
        const saved = Array.isArray(responses[index].userResponse) ? responses[index].userResponse : [];

        (q.options || []).forEach((optText, optIdx) => {
            const label = document.createElement('label');
            label.className = 'option-row';
            label.style.fontSize = `${Math.max(14, zoomLevel - 1)}px`;

            const input = document.createElement('input');
            input.type = inputType;
            input.name = `q_opt_${index}`;
            input.value = optIdx;
            if (saved.includes(optIdx)) input.checked = true;
            input.onchange = () => onOptionChanged();

            const span = document.createElement('span');
            span.textContent = optText;

            label.appendChild(input);
            label.appendChild(span);
            optContainer.appendChild(label);
        });
    }

    updateSummaryCounts();
}

function onOptionChanged() {
    const q = questions[currentQuestionIndex];
    const inputs = document.querySelectorAll(`input[name="q_opt_${currentQuestionIndex}"]:checked`);
    const selected = Array.from(inputs).map(el => parseInt(el.value, 10));
    responses[currentQuestionIndex].userResponse = selected.length > 0 ? selected : null;
    updatePaletteButton(currentQuestionIndex);
    updateSummaryCounts();
}

function onNatInputChanged() {
    const val = document.getElementById('natInput').value.trim();
    responses[currentQuestionIndex].userResponse = val === '' ? null : val;
    updatePaletteButton(currentQuestionIndex);
    updateSummaryCounts();
}

function confirmNatAnswer() {
    onNatInputChanged();
    saveAndNext();
}

function natKey(k) {
    const input = document.getElementById('natInput');
    if (k === 'clear') {
        input.value = '';
    } else if (k === 'del') {
        input.value = input.value.slice(0, -1);
    } else if (k === 'sign') {
        input.value = input.value.startsWith('-') ? input.value.slice(1) : '-' + input.value;
    } else {
        if (k === '.' && input.value.includes('.')) return;
        input.value += k;
    }
    onNatInputChanged();
}

function toggleBookmark() {
    responses[currentQuestionIndex].bookmarked = document.getElementById('bookmarkCheckbox').checked;
    updatePaletteButton(currentQuestionIndex);
    updateSummaryCounts();
}

function clearResponse() {
    responses[currentQuestionIndex].userResponse = null;
    const q = questions[currentQuestionIndex];
    if (q.type === 'NAT') {
        document.getElementById('natInput').value = '';
    } else {
        document.querySelectorAll(`input[name="q_opt_${currentQuestionIndex}"]`).forEach(el => {
            el.checked = false;
        });
    }
    updatePaletteButton(currentQuestionIndex);
    updateSummaryCounts();
}

function prevQuestion() {
    if (currentQuestionIndex > 0) {
        showQuestion(currentQuestionIndex - 1);
    }
}

function saveAndNext() {
    if (currentQuestionIndex < questions.length - 1) {
        showQuestion(currentQuestionIndex + 1);
    } else {
        showQuestion(0);
    }
}

function toggleSidebar() {
    const sb = document.getElementById('summarySidebar');
    const btn = document.getElementById('sidebarToggleBtn');
    sb.classList.toggle('collapsed');
    btn.innerHTML = sb.classList.contains('collapsed') ? '&raquo;' : '&laquo;';
}

function adjustZoom(delta) {
    zoomLevel = Math.min(24, Math.max(13, zoomLevel + delta));
    showQuestion(currentQuestionIndex);
}

function openModal(id) {
    if (id === 'summaryModal') renderSummaryModal();
    document.getElementById(id).classList.add('open');
}

function closeModal(id) {
    document.getElementById(id).classList.remove('open');
}

function openQuestionPaperModal() {
    const body = document.getElementById('questionPaperBody');
    body.innerHTML = '';
    sections.forEach(sec => {
        const h = document.createElement('h3');
        h.textContent = `${sec.name} (${sec.code})`;
        h.style.color = '#1b6cb5';
        body.appendChild(h);

        for (let i = sec.startIdx; i <= sec.endIdx; i++) {
            const q = questions[i];
            const item = document.createElement('div');
            item.style.padding = '8px 0';
            item.style.borderBottom = '1px solid #eee';
            item.innerHTML = `<strong>Q${i - sec.startIdx + 1} (${q.type}, ${q.marks}M):</strong> ${escapeHtml(q.question).replace(/\n/g, '<br>')}`;
            body.appendChild(item);
        }
    });
    openModal('questionPaperModal');
}

function renderSummaryModal() {
    const body = document.getElementById('summaryModalBody');
    let html = '<table class="gate-table"><thead><tr><th>Section</th><th>Total</th><th>Answered</th><th>Bookmarked</th><th>Not Answered</th></tr></thead><tbody>';
    sections.forEach(sec => {
        let tot = sec.endIdx - sec.startIdx + 1;
        let ans = 0, bmk = 0, notAns = 0;
        for (let i = sec.startIdx; i <= sec.endIdx; i++) {
            const st = getStatusKey(responses[i]);
            if (st === 'answered' || st === 'answered_bookmarked') ans++;
            else notAns++;
            if (responses[i].bookmarked) bmk++;
        }
        html += `<tr><td><strong>${sec.code}</strong></td><td>${tot}</td><td>${ans}</td><td>${bmk}</td><td>${notAns}</td></tr>`;
    });
    html += '</tbody></table>';
    body.innerHTML = html;
}

function escapeHtml(str) {
    return String(str)
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;');
}

/* TCS iON GATE Virtual Scientific Calculator */
let calcExpr = '';
let calcAngleMode = 'DEG';
let calcMemory = 0;

function setCalcAngleMode(mode) {
    calcAngleMode = mode === 'RAD' ? 'RAD' : 'DEG';
    const dBtn = document.getElementById('calcDegBtn');
    const rBtn = document.getElementById('calcRadBtn');
    if (dBtn && rBtn) {
        dBtn.style.background = calcAngleMode === 'DEG' ? '#1d4ed8' : '';
        dBtn.style.color = calcAngleMode === 'DEG' ? '#fff' : '';
        rBtn.style.background = calcAngleMode === 'RAD' ? '#1d4ed8' : '';
        rBtn.style.color = calcAngleMode === 'RAD' ? '#fff' : '';
    }
}

function calcMem(op) {
    let cur = 0;
    try { cur = Number(Function(`"use strict"; return (${calcExpr || 0})`)()) || 0; } catch { cur = 0; }
    if (op === 'MC') calcMemory = 0;
    else if (op === 'MS') calcMemory = cur;
    else if (op === 'M+') calcMemory += cur;
    else if (op === 'M-') calcMemory -= cur;
    else if (op === 'MR') {
        calcExpr = String(Number(calcMemory.toFixed(10)));
        document.getElementById('calcDisplay').value = calcExpr;
    }
    const badge = document.getElementById('calcMemBadge');
    if (badge) badge.textContent = `Mem: ${Number(calcMemory.toFixed(6))}`;
}

function factorial(n) {
    n = Math.floor(n);
    if (n < 0 || n > 170) throw new Error('Range');
    let f = 1;
    for (let i = 2; i <= n; i++) f *= i;
    return f;
}

function calcToken(t) {
    calcExpr += t;
    document.getElementById('calcDisplay').value = calcExpr || '0';
}
function calcConst(c) {
    calcExpr += c === 'PI' ? String(Math.PI) : String(Math.E);
    document.getElementById('calcDisplay').value = calcExpr;
}
function calcClear() {
    calcExpr = '';
    document.getElementById('calcDisplay').value = '0';
}
function calcBackspace() {
    calcExpr = calcExpr.slice(0, -1);
    document.getElementById('calcDisplay').value = calcExpr || '0';
}
function calcFn(fn) {
    try {
        const val = Number(Function(`"use strict"; return (${calcExpr || 0})`)());
        const toRad = x => (calcAngleMode === 'DEG' ? (x * Math.PI) / 180 : x);
        const fromRad = x => (calcAngleMode === 'DEG' ? (x * 180) / Math.PI : x);
        let res = val;
        if (fn === 'sin') res = Math.sin(toRad(val));
        else if (fn === 'cos') res = Math.cos(toRad(val));
        else if (fn === 'tan') res = Math.tan(toRad(val));
        else if (fn === 'asin') res = fromRad(Math.asin(val));
        else if (fn === 'acos') res = fromRad(Math.acos(val));
        else if (fn === 'atan') res = fromRad(Math.atan(val));
        else if (fn === 'log') res = Math.log10(val);
        else if (fn === 'ln') res = Math.log(val);
        else if (fn === 'pow10') res = Math.pow(10, val);
        else if (fn === 'exp') res = Math.exp(val);
        else if (fn === 'sqrt') res = Math.sqrt(val);
        else if (fn === 'cbrt') res = Math.cbrt(val);
        else if (fn === 'sq') res = val * val;
        else if (fn === 'cube') res = val * val * val;
        else if (fn === 'inv') res = 1 / val;
        else if (fn === 'fact') res = factorial(val);
        else if (fn === 'abs') res = Math.abs(val);
        if (!Number.isFinite(res)) throw new Error('NaN');
        calcExpr = String(Number(res.toFixed(10)));
        document.getElementById('calcDisplay').value = calcExpr;
    } catch {
        document.getElementById('calcDisplay').value = 'Error';
        calcExpr = '';
    }
}
function calcEval() {
    try {
        const res = Function(`"use strict"; return (${calcExpr || 0})`)();
        if (!Number.isFinite(Number(res))) throw new Error('NaN');
        calcExpr = String(Number(Number(res).toFixed(10)));
        document.getElementById('calcDisplay').value = calcExpr;
    } catch {
        document.getElementById('calcDisplay').value = 'Error';
        calcExpr = '';
    }
}

function confirmSubmitExam() {
    const ansCount = parseInt(document.getElementById('countAnswered').textContent, 10) +
        parseInt(document.getElementById('countAnsweredBookmarked').textContent, 10);
    if (!confirm(`You have answered ${ansCount} out of ${questions.length} questions. Submit exam now?`)) {
        return;
    }
    submitExam();
}

async function submitExam() {
    accumulateCurrentQuestionTime();
    if (timerInterval) clearInterval(timerInterval);

    const timeUsed = Math.max(0, initialDuration - timeLeft);
    const formattedResponses = Object.keys(responses).map(idx => {
        const r = responses[idx];
        return {
            questionId: r.questionId,
            userResponse: r.userResponse,
            confidence: r.confidence || 'CONFIDENT',
            timeSpentSeconds: r.timeSpentSeconds || 0,
            status: getStatusKey(r)
        };
    });

    const payload = {
        attemptId: new Date().toISOString().replace(/[:.]/g, '-'),
        mode: (blueprint && blueprint.mode) || localStorage.getItem('currentBlueprint') || 'STANDARD',
        timeUsed,
        candidateName: localStorage.getItem('userName') || 'BioQuest Candidate',
        rollNo: localStorage.getItem('rollNo') || 'PRACTICE',
        blueprintName: blueprint ? blueprint.name : 'GATE 2027 Biotechnology',
        responses: formattedResponses
    };

    try {
        const res = await fetch(`${API_BASE}/submit`, {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify(payload)
        });
        const result = await res.json();
        if (draftKey) localStorage.removeItem(draftKey);
        localStorage.setItem('lastResult', JSON.stringify({
            ...result,
            candidateName: payload.candidateName,
            rollNo: payload.rollNo,
            blueprintName: payload.blueprintName,
            timeUsed
        }));
        window.location.href = 'review.html';
    } catch (e) {
        console.error('Submit failed', e);
        alert('Failed to submit exam.');
    }
}

function setConfidence(level) {
    if (responses[currentQuestionIndex]) {
        responses[currentQuestionIndex].confidence = level;
        persistDraft();
    }
}

function persistDraft() {
    if (!draftKey || !questions || !questions.length) return;
    const byId = {};
    Object.values(responses).forEach(r => {
        byId[r.questionId] = {
            userResponse: r.userResponse,
            bookmarked: r.bookmarked,
            visited: r.visited,
            confidence: r.confidence || 'CONFIDENT',
            timeSpentSeconds: r.timeSpentSeconds || 0
        };
    });
    const draftObj = {
        attemptId: draftKey,
        blueprintId: currentBlueprintId,
        blueprintName: blueprint ? blueprint.name : currentBlueprintId,
        questionsCount: questions.length,
        timeLeft,
        responses: byId
    };
    try { localStorage.setItem(draftKey, JSON.stringify(draftObj)); } catch {}
    fetch(`${API_BASE}/draft`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(draftObj)
    }).catch(() => {});
    const statusEl = document.getElementById('autosaveStatus');
    if (statusEl) statusEl.textContent = `Saved ${new Date().toLocaleTimeString()}`;
}

async function reportCurrentQuestion() {
    const q = questions[currentQuestionIndex];
    if (!q) return;
    const note = prompt(`Report an issue for ${q.questionCode || 'Q#' + q.id} (typo, ambiguous key, missing unit, etc.):`);
    if (!note || !note.trim()) return;
    try {
        const res = await fetch(`${API_BASE}/report-question`, {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ questionId: q.id, questionCode: q.questionCode, note: note.trim() })
        });
        if (res.ok) alert('Issue logged in data/reports/question-issues.json. Thank you!');
    } catch {
        alert('Could not reach server to log issue.');
    }
}
