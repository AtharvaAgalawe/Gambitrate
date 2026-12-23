(() => {
    "use strict";

    const TIME_CLASSES = ["bullet", "blitz", "rapid", "daily"];

    const els = {
        syncForm: document.getElementById("syncForm"),
        username: document.getElementById("username"),
        syncButton: document.getElementById("syncButton"),
        syncButtonLabel: document.querySelector("#syncButton .button__label"),
        formMessage: document.getElementById("formMessage"),
        syncPanel: document.getElementById("syncPanel"),
        syncIndicator: document.getElementById("syncIndicator"),
        syncStatusLabel: document.getElementById("syncStatusLabel"),
        syncStatusMeta: document.getElementById("syncStatusMeta"),
        syncProgressWrap: document.getElementById("syncProgressWrap"),
        syncProgress: document.getElementById("syncProgress"),
        syncProgressFill: document.getElementById("syncProgressFill"),
        workspace: document.getElementById("workspace"),
        playerTitle: document.getElementById("playerTitle"),
        playerMeta: document.getElementById("playerMeta"),
        refreshButton: document.getElementById("refreshButton"),
        errorBanner: document.getElementById("errorBanner"),
        errorMessage: document.getElementById("errorMessage"),
        dismissError: document.getElementById("dismissError"),
        analysisPanel: document.getElementById("analysisPanel"),
        analysisIndicator: document.getElementById("analysisIndicator"),
        analysisLabel: document.getElementById("analysisLabel"),
        analysisMeta: document.getElementById("analysisMeta"),
        analysisProgressWrap: document.getElementById("analysisProgressWrap"),
        analysisProgress: document.getElementById("analysisProgress"),
        analysisProgressFill: document.getElementById("analysisProgressFill"),
        analysisLoader: document.getElementById("analysisLoader"),
        analysisContent: document.getElementById("analysisContent"),
        filterForm: document.getElementById("filterForm"),
        minGames: document.getElementById("minGames"),
        fromDate: document.getElementById("fromDate"),
        toDate: document.getElementById("toDate"),
        applyFilters: document.getElementById("applyFilters"),
        resetFilters: document.getElementById("resetFilters"),
        openingsPanel: document.getElementById("openingsPanel"),
        tableCount: document.getElementById("tableCount"),
        tabs: [...document.querySelectorAll(".time-tab")],
        colorTabs: [...document.querySelectorAll(".color-tab")],
        timePanel: document.getElementById("timePanel"),
        evalNote: document.getElementById("evalNote"),
        openingsTable: document.getElementById("openingsTable"),
        openingsBody: document.getElementById("openingsBody"),
        tabEmpty: document.getElementById("tabEmpty"),
        emptyState: document.getElementById("emptyState"),
        emptyTitle: document.getElementById("emptyTitle"),
        emptyMessage: document.getElementById("emptyMessage"),
        emptyAction: document.getElementById("emptyAction")
    };

    const state = {
        player: null,
        operationId: 0,
        syncing: false,
        filters: { minGames: 5, from: "", to: "" },
        dataByTimeClass: {},
        activeTimeClass: "rapid",
        activeColor: "white",
        selectMostPlayed: true,
        sortKey: "winRate",
        sortDir: "desc",
        analysis: null,
        analysisTimer: null,
        analysisToken: 0,
        lastAnalysisReload: 0,
        reloadingOpenings: false
    };

    const USERNAME_PATTERN = /^[A-Za-z0-9_-]{1,50}$/;
    const MAX_SYNC_WAIT_MS = 5 * 60 * 1000;
    const intFormat = new Intl.NumberFormat("en-US");

    const escapeHtml = (value) => String(value ?? "").replace(/[&<>"']/g, (character) => ({
        "&": "&amp;",
        "<": "&lt;",
        ">": "&gt;",
        '"': "&quot;",
        "'": "&#39;"
    })[character]);

    const formatPercent = (value, digits = 1) => {
        if (!Number.isFinite(value)) {
            return "—";
        }
        return `${(value * 100).toFixed(digits)}%`;
    };

    const formatInteger = (value) => intFormat.format(Number(value) || 0);

    const formatEval = (value) => {
        if (value === null || value === undefined || !Number.isFinite(Number(value))) {
            return "—";
        }
        const number = Number(value);
        if (Math.abs(number) < 0.005) {
            return "0.00";
        }
        return number > 0 ? `+${number.toFixed(2)}` : `−${Math.abs(number).toFixed(2)}`;
    };

    // Chess.com opening names often end with the move sequence, for example
    // "Ruy Lopez Opening Berlin Defense 4.d3 d6 5.O-O". Keep only the name.
    const trimmedOpeningName = (value) => {
        const cleaned = String(value || "").replace(/\s+/g, " ").trim();
        const moveSequence = cleaned.search(/\s*\d+\.(?:\.\.)?\S*/);
        const name = moveSequence >= 0 ? cleaned.slice(0, moveSequence) : cleaned;
        return name.replace(/[\s.,;:+-]+$/, "").trim();
    };

    const openingName = (group) => trimmedOpeningName(group.openingName) || group.ecoCode || "Unknown opening";

    const side = (color) => String(color || "").toLowerCase() === "black" ? "black" : "white";
    const sideLabel = (color) => side(color) === "black" ? "Black" : "White";
    const sideMark = (color) => `<span class="side-mark side-mark--${side(color)}" aria-hidden="true"></span>`;

    const displayError = (error) => {
        if (error && error.status === 404) {
            return error.message || "That player has not been analyzed yet.";
        }
        return error && error.message ? error.message : "Something went wrong. Try again.";
    };

    class ApiError extends Error {
        constructor(message, status, data) {
            super(message);
            this.name = "ApiError";
            this.status = status;
            this.data = data;
        }
    }

    async function api(path, options = {}) {
        let response;
        try {
            response = await fetch(path, {
                ...options,
                headers: {
                    Accept: "application/json",
                    ...(options.headers || {})
                }
            });
        } catch (error) {
            throw new ApiError("Could not reach the GambitRate API.", 0, null);
        }

        const text = await response.text();
        let data = null;
        if (text) {
            try {
                data = JSON.parse(text);
            } catch (error) {
                data = null;
            }
        }

        if (!response.ok) {
            const message = data && data.message ? data.message : `Request failed (${response.status}).`;
            throw new ApiError(message, response.status, data);
        }
        return data;
    }

    function setFormMessage(message) {
        if (!message) {
            els.formMessage.hidden = true;
            els.formMessage.textContent = "";
            return;
        }
        els.formMessage.hidden = false;
        els.formMessage.textContent = message;
    }

    function showError(message) {
        els.errorMessage.textContent = message;
        els.errorBanner.hidden = false;
    }

    function hideError() {
        els.errorBanner.hidden = true;
        els.errorMessage.textContent = "";
    }

    function setBusy(busy) {
        state.syncing = busy;
        els.syncButton.disabled = busy;
        els.refreshButton.disabled = busy;
        els.applyFilters.disabled = busy;
        els.syncButtonLabel.textContent = busy ? "Analyzing…" : "Analyze";
    }

    function setPlayerInUrl(player) {
        const url = new URL(window.location.href);
        if (player) {
            url.searchParams.set("player", player);
        } else {
            url.searchParams.delete("player");
        }
        window.history.replaceState({}, "", url);
        document.title = player ? `${player} · GambitRate` : "GambitRate";
        if (player) {
            try {
                localStorage.setItem("gambitrate.player", player);
            } catch (error) {
                // localStorage can be disabled; the page still works.
            }
        }
    }

    function readFilters() {
        const formData = new FormData(els.filterForm);
        return {
            minGames: Number(formData.get("minGames")) || 5,
            from: formData.get("from") || "",
            to: formData.get("to") || ""
        };
    }

    function buildQuery(filters, timeClass) {
        const params = new URLSearchParams();
        params.set("timeClass", timeClass);
        params.set("minGames", String(filters.minGames));
        if (filters.from) params.set("from", filters.from);
        if (filters.to) params.set("to", filters.to);
        return params.toString();
    }

    function renderSyncPanel(job) {
        document.body.classList.add("has-report");
        const status = job && job.status ? job.status : "QUEUED";
        const labels = {
            QUEUED: "Getting ready",
            RUNNING: "Fetching your games",
            DONE: "Games updated",
            FAILED: "Could not update"
        };
        const stateName = status === "DONE" ? "done" : status === "FAILED" ? "failed" : "running";
        const total = Number(job?.monthsTotal) || 0;
        const done = Number(job?.monthsDone) || 0;

        els.syncPanel.hidden = false;
        els.syncPanel.dataset.state = stateName;
        els.syncStatusLabel.textContent = labels[status] || "Fetching your games";
        if (status === "RUNNING") {
            els.syncStatusMeta.textContent = total > 0
                ? `${done} of ${total} ${total === 1 ? "month" : "months"} done`
                : "Checking which months you played";
        } else if (status === "DONE") {
            els.syncStatusMeta.textContent = `${total} ${total === 1 ? "month" : "months"} of games saved.`;
        } else if (status === "FAILED") {
            els.syncStatusMeta.textContent = job?.error || "The update did not finish.";
        } else {
            els.syncStatusMeta.textContent = "Waiting to start.";
        }

        const showProgress = status === "RUNNING" || status === "DONE";
        els.syncProgressWrap.hidden = !showProgress;
        if (showProgress) {
            const percent = total > 0 ? Math.round((done / total) * 100) : 0;
            els.syncProgress.setAttribute("aria-valuemax", String(Math.max(total, 1)));
            els.syncProgress.setAttribute("aria-valuenow", String(total > 0 ? done : 0));
            els.syncProgressFill.style.width = status === "DONE" ? "100%" : `${percent}%`;
        }
    }

    function renderSyncError(error) {
        els.syncPanel.hidden = false;
        els.syncPanel.dataset.state = "failed";
        els.syncStatusLabel.textContent = "Could not update";
        els.syncStatusMeta.textContent = displayError(error);
        els.syncProgressWrap.hidden = true;
    }

    function showLoading() {
        document.body.classList.add("has-report");
        els.workspace.hidden = false;
        els.workspace.setAttribute("aria-busy", "true");
        els.analysisLoader.hidden = false;
        els.analysisContent.hidden = true;
        els.playerTitle.textContent = state.player || "Player";
        els.playerMeta.textContent = "Loading analysis…";
    }

    function hideLoading() {
        els.workspace.removeAttribute("aria-busy");
        els.analysisLoader.hidden = true;
        els.analysisContent.hidden = false;
    }

    function openingCount(timeClass) {
        const data = state.dataByTimeClass[timeClass];
        return Array.isArray(data?.openings) ? data.openings.length : 0;
    }

    function totalGames(timeClass) {
        const data = state.dataByTimeClass[timeClass];
        if (!Array.isArray(data?.openings)) return 0;
        return data.openings.reduce((sum, group) => sum + (Number(group.games) || 0), 0);
    }

    function activeData() {
        return state.dataByTimeClass[state.activeTimeClass] || { openings: [] };
    }

    function activeOpenings() {
        const openings = Array.isArray(activeData().openings) ? activeData().openings : [];
        return openings.filter((group) => side(group.color) === state.activeColor);
    }

    function activeColorLabel() {
        return state.activeColor === "black" ? "Black" : "White";
    }

    function renderPlayerMeta(data) {
        const filters = data?.filters || state.filters;
        const pieces = [];
        pieces.push(`at least ${filters.minGames || 5} games per opening`);
        if (filters.from || filters.to) {
            const from = filters.from || "the start";
            const to = filters.to || "today";
            pieces.push(`${from} to ${to}`);
        }
        pieces.push("separate list for each time control");
        els.playerMeta.textContent = pieces.join(" · ");
    }

    function renderAnalysisPanel() {
        const status = state.analysis;
        if (!status) {
            els.analysisPanel.hidden = true;
            return;
        }
        if (!status.enabled) {
            els.analysisPanel.hidden = false;
            els.analysisPanel.dataset.state = "failed";
            els.analysisLabel.textContent = "Stockfish analysis is disabled";
            els.analysisMeta.textContent = "Average evaluations are unavailable.";
            els.analysisProgressWrap.hidden = true;
            return;
        }
        if (status.error) {
            els.analysisPanel.hidden = false;
            els.analysisPanel.dataset.state = "failed";
            els.analysisLabel.textContent = "Stockfish evaluation unavailable";
            els.analysisMeta.textContent = status.error;
            els.analysisProgressWrap.hidden = true;
            return;
        }
        if (status.running || Number(status.pendingGames) > 0) {
            const total = Number(status.totalGames) || 0;
            const analyzed = Number(status.analyzedGames) || 0;
            const fullMoves = Math.round((Number(status.openingPlies) || 12) / 2);
            els.analysisPanel.hidden = false;
            els.analysisPanel.dataset.state = "running";
            els.analysisLabel.textContent = status.running
                ? "Evaluating openings with Stockfish"
                : "Waiting to evaluate openings";
            els.analysisMeta.textContent = total > 0
                ? `${formatInteger(analyzed)} of ${formatInteger(total)} games analyzed · depth ${status.depth}, after ${fullMoves} moves`
                : "Checking games…";
            els.analysisProgressWrap.hidden = false;
            const percent = total > 0 ? Math.round((analyzed / total) * 100) : 0;
            els.analysisProgress.setAttribute("aria-valuemax", String(Math.max(total, 1)));
            els.analysisProgress.setAttribute("aria-valuenow", String(analyzed));
            els.analysisProgressFill.style.width = `${percent}%`;
            return;
        }
        els.analysisPanel.hidden = true;
    }

    function renderEvalNote(groups) {
        const status = state.analysis;
        const openingPlies = Number(status?.openingPlies) || 12;
        const depth = Number(status?.depth) || 12;
        const fullMoves = Math.round(openingPlies / 2);
        const openings = Array.isArray(groups) ? groups : [];
        const games = openings.reduce((sum, group) => sum + (Number(group.games) || 0), 0);
        const evaluated = openings.reduce((sum, group) => sum + (Number(group.openingEvalGames) || 0), 0);
        const coverage = games > 0 ? (evaluated / games) * 100 : 0;
        const coverageText = evaluated > 0 || games > 0
            ? `Evaluated in ${formatInteger(evaluated)} of ${formatInteger(games)} ${activeColorLabel().toLowerCase()} games (${coverage.toFixed(1)}%).`
            : "";
        els.evalNote.textContent = `Avg eval is Stockfish depth ${depth} after ${fullMoves} full moves, from your side. ${coverageText}`;
    }

    function sortGroups(groups) {
        const key = state.sortKey;
        const direction = state.sortDir === "asc" ? 1 : -1;
        const value = (group) => {
            if (key === "opening") return openingName(group).toLowerCase();
            if (key === "avgOpeningEval") {
                return group.avgOpeningEval === null || group.avgOpeningEval === undefined
                    ? null
                    : Number(group.avgOpeningEval);
            }
            return Number(group.winRate) || 0;
        };
        return [...groups].sort((a, b) => {
            const left = value(a);
            const right = value(b);
            if (left === null && right === null) return 0;
            if (left === null) return 1;
            if (right === null) return -1;
            if (typeof left === "string") {
                return left.localeCompare(right) * direction;
            }
            return (left - right) * direction;
        });
    }

    function updateSortHeaders() {
        els.openingsTable.querySelectorAll("th[data-key]").forEach((header) => {
            if (header.dataset.key === state.sortKey) {
                header.setAttribute("aria-sort", state.sortDir === "asc" ? "ascending" : "descending");
            } else {
                header.removeAttribute("aria-sort");
            }
        });
    }

    function renderTabs() {
        els.tabs.forEach((tab) => {
            const timeClass = tab.dataset.timeClass;
            const selected = timeClass === state.activeTimeClass;
            tab.setAttribute("aria-selected", selected ? "true" : "false");
            tab.tabIndex = selected ? 0 : -1;
            const count = tab.querySelector(".time-tab__count");
            const games = totalGames(timeClass);
            count.textContent = games > 0 ? formatInteger(games) : "";
        });
        const activeTab = els.tabs.find((tab) => tab.dataset.timeClass === state.activeTimeClass);
        if (activeTab) {
            els.timePanel.setAttribute("aria-labelledby", activeTab.id);
        }
    }

    function renderColorTabs() {
        els.colorTabs.forEach((tab) => {
            tab.setAttribute("aria-pressed", tab.dataset.color === state.activeColor ? "true" : "false");
        });
    }

    function renderTable() {
        const groups = activeOpenings();
        const sorted = sortGroups(groups);
        const games = groups.reduce((sum, group) => sum + (Number(group.games) || 0), 0);
        els.tableCount.textContent = groups.length
            ? `${activeColorLabel()} · ${formatInteger(groups.length)} ${groups.length === 1 ? "opening" : "openings"} · ${formatInteger(games)} games`
            : "";
        els.openingsBody.innerHTML = sorted.map((group) => {
            const evalValue = group.avgOpeningEval === null || group.avgOpeningEval === undefined
                ? null
                : Number(group.avgOpeningEval);
            const evalClass = evalValue === null ? "muted"
                : evalValue >= 0.15 ? "is-gain"
                    : evalValue <= -0.15 ? "is-cost" : "muted";
            const evalGames = Number(group.openingEvalGames) || 0;
            const coverage = Math.round((Number(group.openingEvalCoverage) || 0) * 100);
            const evalTitle = evalGames > 0
                ? `Based on ${formatInteger(evalGames)} of ${formatInteger(group.games)} evaluated games (${coverage}%).`
                : "No evaluated games in this opening yet.";
            return `
                <tr>
                    <td>
                        <div class="opening-cell">
                            ${sideMark(group.color)}
                            <span class="opening-cell__name" title="${escapeHtml(openingName(group))} · as ${escapeHtml(sideLabel(group.color))}">${escapeHtml(openingName(group))}</span>
                            <span class="visually-hidden">as ${escapeHtml(sideLabel(group.color))}</span>
                        </div>
                    </td>
                    <td class="numeric">${formatPercent(group.winRate)}</td>
                    <td class="numeric eval-text ${evalClass}" title="${escapeHtml(evalTitle)}">${formatEval(evalValue)}</td>
                </tr>
            `;
        }).join("");
        const isEmpty = sorted.length === 0;
        els.tabEmpty.hidden = !isEmpty;
        els.tabEmpty.textContent = `No ${activeColorLabel().toLowerCase()} openings in this time control meet these filters.`;
        els.openingsTable.hidden = isEmpty;
        renderEvalNote(groups);
        updateSortHeaders();
    }

    function renderWorkspaceContent() {
        const data = activeData();
        renderPlayerMeta(data);
        renderTabs();
        renderColorTabs();
        renderTable();
        const anyOpenings = TIME_CLASSES.some((timeClass) => openingCount(timeClass) > 0);
        els.openingsPanel.hidden = !anyOpenings;
        els.emptyState.hidden = anyOpenings;
        if (!anyOpenings) {
            els.emptyTitle.textContent = "No openings meet these filters.";
            const message = TIME_CLASSES
                .map((timeClass) => state.dataByTimeClass[timeClass]?.message)
                .find((value) => value);
            els.emptyMessage.textContent = message
                || "Try lowering the games-per-opening filter or widening the date range.";
            els.emptyAction.hidden = false;
            els.emptyAction.textContent = "Reset filters";
            els.emptyAction.onclick = resetFilters;
        } else {
            els.emptyAction.hidden = true;
            els.emptyAction.onclick = null;
        }
    }

    function renderWorkspace(options = {}) {
        if (options.selectMostPlayed) {
            let bestClass = TIME_CLASSES[0];
            let bestGames = -1;
            for (const timeClass of TIME_CLASSES) {
                const games = totalGames(timeClass);
                if (games > bestGames) {
                    bestGames = games;
                    bestClass = timeClass;
                }
            }
            state.activeTimeClass = bestClass;
        }
        els.workspace.hidden = false;
        els.playerTitle.textContent = state.player;
        hideLoading();
        renderWorkspaceContent();
        renderAnalysisPanel();
    }

    async function fetchOpeningsForAllTimeClasses(player, operationId) {
        const results = await Promise.all(TIME_CLASSES.map((timeClass) =>
            api(`/api/players/${encodeURIComponent(player)}/openings?${buildQuery(state.filters, timeClass)}`)
        ));
        if (operationId !== state.operationId) {
            return null;
        }
        const byTimeClass = {};
        TIME_CLASSES.forEach((timeClass, index) => {
            byTimeClass[timeClass] = results[index];
        });
        state.dataByTimeClass = byTimeClass;
        return byTimeClass;
    }

    async function loadOpenings(player, operationId) {
        showLoading();
        hideError();
        state.filters = readFilters();
        try {
            const data = await fetchOpeningsForAllTimeClasses(player, operationId);
            if (data === null) return;
            const first = data.rapid || data[TIME_CLASSES[0]];
            state.player = first?.username || player;
            setPlayerInUrl(state.player);
            renderWorkspace({ selectMostPlayed: state.selectMostPlayed });
            state.selectMostPlayed = false;
        } catch (error) {
            if (operationId !== state.operationId) return;
            hideLoading();
            if (error.status === 404) {
                els.workspace.hidden = true;
                document.body.classList.remove("has-report");
                setFormMessage(`No games saved for "${player}" yet. Use "Analyze" to fetch them.`);
                els.username.focus();
                return;
            }
            if (Object.keys(state.dataByTimeClass).length) {
                document.body.classList.add("has-report");
                els.workspace.hidden = false;
                els.analysisContent.hidden = false;
                showError(displayError(error));
            } else {
                els.workspace.hidden = true;
                document.body.classList.remove("has-report");
                setFormMessage(displayError(error));
            }
        }
    }

    async function refreshOpeningsSilently(operationId) {
        if (state.reloadingOpenings || operationId !== state.operationId || !state.player) return;
        state.reloadingOpenings = true;
        state.lastAnalysisReload = Date.now();
        try {
            const data = await fetchOpeningsForAllTimeClasses(state.player, operationId);
            if (data !== null) {
                renderWorkspaceContent();
            }
        } catch (error) {
            // Keep the current table; the next poll or manual refresh can recover.
        } finally {
            state.reloadingOpenings = false;
        }
    }

    function stopAnalysisPolling() {
        state.analysisToken++;
        if (state.analysisTimer) {
            window.clearTimeout(state.analysisTimer);
            state.analysisTimer = null;
        }
    }

    async function fetchAnalysisStatus(player) {
        return api(`/api/players/${encodeURIComponent(player)}/analysis/status`);
    }

    async function ensureAnalysisAndPoll(player, operationId) {
        let status;
        try {
            status = await fetchAnalysisStatus(player);
        } catch (error) {
            state.analysis = null;
            renderAnalysisPanel();
            return;
        }
        if (operationId !== state.operationId) return;
        if (status.enabled && !status.running && Number(status.pendingGames) > 0 && !status.error) {
            try {
                status = await api(`/api/players/${encodeURIComponent(player)}/analysis`, { method: "POST" });
            } catch (error) {
                // Status is still useful even if starting failed.
            }
        }
        if (operationId !== state.operationId) return;
        state.analysis = status;
        renderAnalysisPanel();
        if (status && status.enabled && !status.error && (status.running || Number(status.pendingGames) > 0)) {
            startAnalysisPolling(player, operationId);
        }
    }

    function startAnalysisPolling(player, operationId) {
        stopAnalysisPolling();
        const token = state.analysisToken;
        const tick = async () => {
            if (token !== state.analysisToken || operationId !== state.operationId) return;
            let status;
            try {
                status = await fetchAnalysisStatus(player);
            } catch (error) {
                return;
            }
            if (token !== state.analysisToken || operationId !== state.operationId) return;
            const previous = state.analysis;
            state.analysis = status;
            renderAnalysisPanel();
            const analyzedChanged = !previous || Number(previous.analyzedGames) !== Number(status.analyzedGames);
            const pending = Number(status.pendingGames) > 0;
            if (status.error || !status.enabled) {
                return;
            }
            if (!status.running && pending) {
                try {
                    status = await api(`/api/players/${encodeURIComponent(player)}/analysis`, { method: "POST" });
                    if (token !== state.analysisToken || operationId !== state.operationId) return;
                    state.analysis = status;
                    renderAnalysisPanel();
                } catch (error) {
                    // Try again on the next tick.
                }
            }
            if (analyzedChanged && Date.now() - state.lastAnalysisReload >= 5000) {
                await refreshOpeningsSilently(operationId);
                if (token !== state.analysisToken || operationId !== state.operationId) return;
                renderAnalysisPanel();
            }
            if (status.running || (Number(status.pendingGames) > 0 && status.enabled && !status.error)) {
                state.analysisTimer = window.setTimeout(tick, 1500);
            } else if (analyzedChanged && Date.now() - state.lastAnalysisReload >= 200) {
                await refreshOpeningsSilently(operationId);
            }
        };
        state.analysisTimer = window.setTimeout(tick, 900);
    }

    async function pollJob(username, operationId) {
        const startedAt = Date.now();
        while (Date.now() - startedAt < MAX_SYNC_WAIT_MS) {
            await new Promise((resolve) => window.setTimeout(resolve, 1200));
            if (operationId !== state.operationId) {
                return null;
            }
            const job = await api(`/api/players/${encodeURIComponent(username)}/sync/status`);
            renderSyncPanel(job);
            if (job.status === "DONE") {
                return job;
            }
            if (job.status === "FAILED") {
                throw new ApiError(job.error || "The update failed.", 0, job);
            }
        }
        throw new ApiError("The update is taking longer than five minutes. Check the status again shortly.", 0, null);
    }

    async function startSync(rawUsername) {
        const username = String(rawUsername || "").trim().toLowerCase();
        if (!USERNAME_PATTERN.test(username)) {
            setFormMessage("Use 1–50 letters, digits, underscores, or hyphens.");
            els.username.focus();
            return;
        }

        stopAnalysisPolling();
        const operationId = ++state.operationId;
        state.player = username;
        state.dataByTimeClass = {};
        state.analysis = null;
        state.selectMostPlayed = true;
        state.activeColor = "white";
        state.sortKey = "winRate";
        state.sortDir = "desc";
        els.username.value = username;
        setPlayerInUrl(username);
        setFormMessage("");
        hideError();
        els.workspace.hidden = true;
        els.analysisPanel.hidden = true;
        setBusy(true);
        renderSyncPanel({ status: "QUEUED", username, monthsTotal: 0, monthsDone: 0 });

        try {
            const job = await api(`/api/players/${encodeURIComponent(username)}/sync`, { method: "POST" });
            if (operationId !== state.operationId) return;
            renderSyncPanel(job);

            const finished = await pollJob(username, operationId);
            if (!finished || operationId !== state.operationId) return;
            await loadOpenings(username, operationId);
            if (operationId !== state.operationId) return;
            await ensureAnalysisAndPoll(username, operationId);
        } catch (error) {
            if (operationId !== state.operationId) return;
            renderSyncError(error);
            setFormMessage(displayError(error));
            els.workspace.hidden = true;
        } finally {
            if (operationId === state.operationId) {
                setBusy(false);
            }
        }
    }

    async function loadExistingPlayer(player) {
        const operationId = ++state.operationId;
        state.player = player;
        state.dataByTimeClass = {};
        state.analysis = null;
        state.selectMostPlayed = true;
        state.activeColor = "white";
        state.sortKey = "winRate";
        state.sortDir = "desc";
        els.username.value = player;
        setPlayerInUrl(player);
        await loadOpenings(player, operationId);
        if (operationId !== state.operationId) return;
        await ensureAnalysisAndPoll(player, operationId);
    }

    async function applyFilters(event) {
        event.preventDefault();
        if (!state.player || state.syncing) return;
        const filters = readFilters();
        if (filters.from && filters.to && filters.from > filters.to) {
            setFormMessage("The start date must be on or before the end date.");
            return;
        }
        setFormMessage("");
        state.filters = filters;
        const operationId = state.operationId;
        await loadOpenings(state.player, operationId);
    }

    function resetFilters() {
        els.minGames.value = "5";
        els.fromDate.value = "";
        els.toDate.value = "";
        setFormMessage("");
        if (state.player && !state.syncing) {
            state.filters = readFilters();
            const operationId = state.operationId;
            loadOpenings(state.player, operationId);
        }
    }

    function selectTimeClass(timeClass) {
        if (!TIME_CLASSES.includes(timeClass) || timeClass === state.activeTimeClass) return;
        state.activeTimeClass = timeClass;
        renderTabs();
        renderTable();
    }

    function selectColor(color) {
        if (!["white", "black"].includes(color) || color === state.activeColor) return;
        state.activeColor = color;
        renderColorTabs();
        renderTable();
    }

    function bindEvents() {
        els.syncForm.addEventListener("submit", (event) => {
            event.preventDefault();
            startSync(els.username.value);
        });

        els.refreshButton.addEventListener("click", () => {
            if (state.player) startSync(state.player);
        });

        els.filterForm.addEventListener("submit", applyFilters);
        els.resetFilters.addEventListener("click", resetFilters);
        els.dismissError.addEventListener("click", hideError);

        els.tabs.forEach((tab) => {
            tab.addEventListener("click", () => selectTimeClass(tab.dataset.timeClass));
            tab.addEventListener("keydown", (event) => {
                const currentIndex = TIME_CLASSES.indexOf(tab.dataset.timeClass);
                let nextIndex = null;
                if (event.key === "ArrowRight") nextIndex = (currentIndex + 1) % TIME_CLASSES.length;
                if (event.key === "ArrowLeft") nextIndex = (currentIndex - 1 + TIME_CLASSES.length) % TIME_CLASSES.length;
                if (event.key === "Home") nextIndex = 0;
                if (event.key === "End") nextIndex = TIME_CLASSES.length - 1;
                if (nextIndex !== null) {
                    event.preventDefault();
                    const nextClass = TIME_CLASSES[nextIndex];
                    selectTimeClass(nextClass);
                    const nextTab = els.tabs.find((item) => item.dataset.timeClass === nextClass);
                    if (nextTab) nextTab.focus();
                }
            });
        });

        els.colorTabs.forEach((tab) => {
            tab.addEventListener("click", () => selectColor(tab.dataset.color));
        });

        els.openingsTable.querySelector("thead").addEventListener("click", (event) => {
            const header = event.target.closest("th[data-key]");
            if (!header) return;
            const key = header.dataset.key;
            if (!key) return;
            if (state.sortKey === key) {
                state.sortDir = state.sortDir === "asc" ? "desc" : "asc";
            } else {
                state.sortKey = key;
                state.sortDir = key === "opening" ? "asc" : "desc";
            }
            renderTable();
        });
    }

    function initialize() {
        bindEvents();

        let player = new URLSearchParams(window.location.search).get("player");
        if (!player) {
            try {
                player = localStorage.getItem("gambitrate.player");
            } catch (error) {
                player = null;
            }
        }

        if (player && USERNAME_PATTERN.test(player)) {
            loadExistingPlayer(player.toLowerCase());
        }
    }

    initialize();
})();
