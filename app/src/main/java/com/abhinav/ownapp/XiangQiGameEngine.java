package com.abhinav.ownapp;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;

/** Standalone Realistic XiangQi (Chinese Chess) Engine & Renderer with Full 2018 WXF Rules & High-Contrast Wooden Board. */
@SuppressWarnings("SpellCheckingInspection")
public class XiangQiGameEngine {

    public interface Callback {
        void onPlayWoodMove(); void onPlayCapture(); void onPlayCheck(); void onPlayWin();
        void onVibrate(int ms); void onSpawnParticles(float x, float y, int color);
        void onGameOver(String title, String scoreText, boolean victory); void onRequestInvalidate();
    }

    private static final class Move {
        final int fr, fc, tr, tc;
        Move(int fr, int fc, int tr, int tc) { this.fr = fr; this.fc = fc; this.tr = tr; this.tc = tc; }
    }

    private static final class HistoryEntry {
        final long hash; final int[][] bSnap, idSnap; final boolean redToMove, moverRed, gaveCheck; final int chasedMask;
        HistoryEntry(long hash, int[][] bSnap, int[][] idSnap, boolean redToMove, boolean moverRed, boolean gaveCheck, int chasedMask) {
            this.hash = hash; this.bSnap = bSnap; this.idSnap = idSnap; this.redToMove = redToMove;
            this.moverRed = moverRed; this.gaveCheck = gaveCheck; this.chasedMask = chasedMask;
        }
    }

    private static final class RepVerdict {
        final int count, redRank, blkRank; // Rank: 0=Permitted, 1=Perpetual Chase, 2=Perpetual Check
        RepVerdict(int count, int redRank, int blkRank) { this.count = count; this.redRank = redRank; this.blkRank = blkRank; }
    }

    // Piece codes: +1 to +7 = Red (bottom), -1 to -7 = Black (top); 1=Gen, 2=Adv, 3=Ele, 4=Hor, 5=Cha, 6=Can, 7=Sol
    private static final String[] RED_GLYPHS = {"", "帥", "仕", "相", "傌", "車", "炮", "兵"};
    private static final String[] BLK_GLYPHS = {"", "將", "士", "象", "馬", "車", "砲", "卒"};
    private static final int[] PIECE_VALUES = {0, 10000, 210, 210, 420, 920, 460, 110};
    private static final int DRAW_NATURAL_PLIES = 100, NATURAL_CHECK_CAP = 10;

    private static final long[][][] Z_PIECE = new long[10][9][15];
    private static final long Z_RED_TURN;
    static {
        Random zr = new Random(0x5849414E475149L);
        for (int r = 0; r < 10; r++) for (int c = 0; c < 9; c++) for (int p = 0; p < 15; p++) Z_PIECE[r][c][p] = zr.nextLong();
        Z_RED_TURN = zr.nextLong();
    }

    private final float dp; private final Callback callback;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicInteger sessionId = new AtomicInteger(0);
    private int themeMode = 1, colCard = 0xFF242730, colCardBorder = 0xFF333846, colTextPrimary = Color.WHITE;
    private int colTextSecondary = 0xFFA0A9BC, colDarkPill = 0xFF171A22, colPillTile = 0xFFDCE4FF;
    private int colToastBg = 0xDD1E232E, colToastText = 0xFFDCE4FF;

    private final RectF boardRect = new RectF(), scoreRect = new RectF(), tmpRect = new RectF(); private final Rect srcRect = new Rect();
    private float gridLeft, gridTop, cellStep;
    private Bitmap boardCache; private int cachedBoardW = -1, cachedBoardH = -1, cachedPiecePx = -1;
    private final Bitmap[] pieceCache = new Bitmap[15];

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG), bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG), textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final int[][] board = new int[10][9], idBoard = new int[10][9];
    private final List<Move> legalMoves = new ArrayList<>(), selectedMoves = new ArrayList<>();
    private final List<HistoryEntry> history = new ArrayList<>();

    private boolean vsComputer = true, redTurn = true, computerThinking, gameOver;
    private int redPieces = 16, blackPieces = 16, moveCount, quietPlies, quietChecks;
    private int selR = -1, selC = -1, lastFR = -1, lastFC = -1, lastTR = -1, lastTC = -1;
    private float animProgress = 1f, checkPulse, toastTimer;
    private int animPiece, animFR, animFC, animTR, animTC;
    private String toastText = "", repWarningTag = "";

    public XiangQiGameEngine(float dp, Callback callback) {
        this.dp = dp; this.callback = callback;
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setStrokeCap(Paint.Cap.ROUND); strokePaint.setStrokeJoin(Paint.Join.ROUND);
        textPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
    }

    public void setThemeColors(int themeMode, int card, int border, int textPrimary, int textSecondary,
                               int darkPill, int pillTile, int toastBg, int toastText) {
        this.themeMode = themeMode; this.colCard = card; this.colCardBorder = border; this.colTextPrimary = textPrimary;
        this.colTextSecondary = textSecondary; this.colDarkPill = darkPill; this.colPillTile = pillTile;
        this.colToastBg = toastBg; this.colToastText = toastText;
    }

    public void setVsComputer(boolean vsComputer) { this.vsComputer = vsComputer; }

    public void setLayout(RectF area, RectF score) {
        if (area == null || score == null || area.width() <= 1f || area.height() <= 1f) return;
        float aspect = 0.905f, w = area.width(), h = area.height();
        if (w / Math.max(1f, h) > aspect) w = h * aspect; else h = w / aspect;
        boardRect.set(area.centerX() - w * 0.5f, area.centerY() - h * 0.5f, area.centerX() + w * 0.5f, area.centerY() + h * 0.5f);
        scoreRect.set(score);

        float padX = boardRect.width() * 0.088f, padY = boardRect.height() * 0.082f;
        cellStep = Math.min((boardRect.width() - padX * 2f) / 8f, (boardRect.height() - padY * 2f) / 9f);
        gridLeft = boardRect.centerX() - cellStep * 4f; gridTop = boardRect.centerY() - cellStep * 4.5f;

        int bW = Math.max(128, Math.round(boardRect.width())), bH = Math.max(128, Math.round(boardRect.height()));
        if (Math.abs(bW - cachedBoardW) > 4 || Math.abs(bH - cachedBoardH) > 4) rebuildBoardCache(bW, bH);
        int pPx = Math.max(36, Math.round(cellStep * 0.98f));
        if (Math.abs(pPx - cachedPiecePx) > 3) rebuildPieceCaches(pPx);
    }

    public void start() {
        sessionId.incrementAndGet(); mainHandler.removeCallbacksAndMessages(null);
        gameOver = false; redTurn = true; computerThinking = false; moveCount = 0; quietPlies = 0; quietChecks = 0;
        selR = selC = lastFR = lastFC = lastTR = lastTC = -1; animProgress = 1f; animPiece = 0;
        toastText = ""; toastTimer = 0f; repWarningTag = ""; history.clear(); selectedMoves.clear();

        for (int r = 0; r < 10; r++) { Arrays.fill(board[r], 0); Arrays.fill(idBoard[r], -1); }
        int[] back = {5, 4, 3, 2, 1, 2, 3, 4, 5}; int redId = 0, blkId = 16;
        for (int c = 0; c < 9; c++) { board[0][c] = -back[c]; idBoard[0][c] = blkId++; board[9][c] = back[c]; idBoard[9][c] = redId++; }
        board[2][1] = -6; idBoard[2][1] = blkId++; board[2][7] = -6; idBoard[2][7] = blkId++;
        board[7][1] = 6; idBoard[7][1] = redId++; board[7][7] = 6; idBoard[7][7] = redId++;
        for (int c = 0; c < 9; c += 2) { board[3][c] = -7; idBoard[3][c] = blkId++; board[6][c] = 7; idBoard[6][c] = redId++; }

        history.add(new HistoryEntry(computeHash(board, true), copyBoard(board), copyBoard(idBoard), true, false, false, 0));
        recountAndRefreshMoves(); callback.onRequestInvalidate();
    }

    public void cancelPending() { sessionId.incrementAndGet(); computerThinking = false; mainHandler.removeCallbacksAndMessages(null); }

    public void release() {
        cancelPending();
        Bitmap oldBoard = boardCache; boardCache = null; cachedBoardW = cachedBoardH = -1;
        if (oldBoard != null && !oldBoard.isRecycled()) oldBoard.recycle();
        for (int i = 0; i < pieceCache.length; i++) {
            Bitmap oldPiece = pieceCache[i]; pieceCache[i] = null;
            if (oldPiece != null && !oldPiece.isRecycled()) oldPiece.recycle();
        }
        cachedPiecePx = -1;
    }

    public String getHudStatusText() {
        if (computerThinking) return "Computer Thinking...";
        boolean chk = isGeneralInCheck(board, redTurn);
        String who = redTurn ? "Red's Turn" : (vsComputer ? "Computer's Turn" : "Black's Turn");
        if (!repWarningTag.isEmpty()) return who + " • " + repWarningTag;
        return chk ? (who + " • Check!") : (who + " • " + redPieces + ":" + blackPieces);
    }

    // ==================== INPUT & GAMEPLAY (WXF FAIR-PLAY ENFORCED) ====================

    public void handleTouch(float x, float y) {
        if (gameOver || computerThinking || cellStep <= 0f || (vsComputer && !redTurn)) return;
        float margin = cellStep * 0.56f;
        if (x < gridLeft - margin || x > gridLeft + cellStep * 8f + margin
                || y < gridTop - margin || y > gridTop + cellStep * 9f + margin) { selR = selC = -1; selectedMoves.clear(); return; }
        int col = Math.round((x - gridLeft) / cellStep), row = Math.round((y - gridTop) / cellStep);
        if (!inBounds(row, col)) return;

        for (int i = 0; i < selectedMoves.size(); i++) {
            Move m = selectedMoves.get(i);
            if (m.tr == row && m.tc == col) { executeMove(m); return; }
        }
        int tapped = board[row][col];
        if ((redTurn && tapped > 0) || (!redTurn && tapped < 0)) {
            selectedMoves.clear();
            for (Move m : legalMoves) if (m.fr == row && m.fc == col) selectedMoves.add(m);
            if (!selectedMoves.isEmpty()) { selR = row; selC = col; callback.onVibrate(14); }
            else {
                selR = selC = -1; callback.onVibrate(18);
                if (isGeneralInCheck(board, redTurn)) { toastText = "Must resolve Check!"; toastTimer = 1.6f; }
            }
        } else { selR = selC = -1; selectedMoves.clear(); }
    }

    private void executeMove(Move m) {
        boolean moverRed = redTurn; int[][] bBefore = copyBoard(board), idBefore = copyBoard(idBoard);
        int piece = board[m.fr][m.fc], movedId = idBoard[m.fr][m.fc], target = board[m.tr][m.tc];

        board[m.fr][m.fc] = 0; idBoard[m.fr][m.fc] = -1;
        board[m.tr][m.tc] = piece; idBoard[m.tr][m.tc] = movedId;
        animPiece = piece; animFR = m.fr; animFC = m.fc; animTR = m.tr; animTC = m.tc; animProgress = 0f;
        lastFR = m.fr; lastFC = m.fc; lastTR = m.tr; lastTC = m.tc; selR = selC = -1; selectedMoves.clear(); repWarningTag = ""; moveCount++;

        if (target != 0) callback.onSpawnParticles(gridLeft + m.tc * cellStep, gridTop + m.tr * cellStep, target > 0 ? 0xFFDC2626 : 0xFF38BDF8);

        redTurn = !redTurn; boolean inCheck = isGeneralInCheck(board, redTurn);
        if (target != 0) { quietPlies = 0; quietChecks = 0; }
        else if (inCheck) { quietChecks++; if (quietChecks <= NATURAL_CHECK_CAP) quietPlies++; }
        else quietPlies++;

        int chasedMask = inCheck ? 0 : computeChasedMask(bBefore, idBefore, board, idBoard, moverRed, m);
        history.add(new HistoryEntry(computeHash(board, redTurn), copyBoard(board), copyBoard(idBoard), redTurn, moverRed, inCheck, chasedMask));
        recountAndRefreshMoves();

        if (inCheck) {
            callback.onPlayCheck(); callback.onVibrate(30);
            toastText = (redTurn ? "Red" : (vsComputer ? "Computer" : "Black")) + " General in Check!"; toastTimer = 2.0f;
        } else if (target != 0) { callback.onPlayCapture(); callback.onVibrate(22); }
        else { callback.onPlayWoodMove(); callback.onVibrate(14); }

        if (legalMoves.isEmpty()) {
            gameOver = true; boolean redWon = !redTurn;
            callback.onPlayWin();
            callback.onGameOver(inCheck ? "Checkmate!" : "Stalemate!", sideLabel(redWon) + " Wins  •  Moves: " + moveCount, redWon || !vsComputer);
            return;
        }
        if (isInsufficientMaterial(board)) { gameOver = true; callback.onGameOver("Draw!", "Insufficient material  •  Moves: " + moveCount, false); return; }

        RepVerdict rv = evaluateRepetition(history);
        if (rv.count >= 4) {
            gameOver = true;
            if (rv.redRank != rv.blkRank) {
                boolean redWon = rv.blkRank > rv.redRank; int foulRank = redWon ? rv.blkRank : rv.redRank;
                callback.onPlayWin();
                callback.onGameOver("Rule Violation!", sideLabel(redWon) + " Wins  •  " + sideLabel(!redWon) + " " + foulName(foulRank), redWon || !vsComputer);
            } else callback.onGameOver("Draw!", "4-Fold Repetition  •  Moves: " + moveCount, false);
            return;
        } else if (rv.count == 3) {
            if (rv.redRank > rv.blkRank) { repWarningTag = "Red Must Vary!"; toastText = "Arbiter Warning: Red " + foulName(rv.redRank) + " — Vary move or lose!"; }
            else if (rv.blkRank > rv.redRank) { repWarningTag = sideLabel(false) + " Must Vary!"; toastText = "Arbiter Warning: " + sideLabel(false) + " " + foulName(rv.blkRank) + " — Vary move or lose!"; }
            else { repWarningTag = "3-Fold Repetition"; toastText = "3-Fold Repetition • One more cycle = Draw"; }
            toastTimer = 3.2f; callback.onVibrate(26);
        }
        if (quietPlies >= DRAW_NATURAL_PLIES) { gameOver = true; callback.onGameOver("Draw!", "Natural Movecount (50 moves)  •  Moves: " + moveCount, false); return; }

        if (vsComputer && !redTurn && !gameOver) {
            computerThinking = true; final int runId = sessionId.get();
            mainHandler.postDelayed(() -> runComputerAsync(runId), 340);
        }
        callback.onRequestInvalidate();
    }

    private String sideLabel(boolean isRed) { return isRed ? "Red" : (vsComputer ? "Computer" : "Black"); }
    private static String foulName(int rank) { return rank == 2 ? "Perpetual Check" : "Perpetual Chase"; }

    private void recountAndRefreshMoves() {
        redPieces = 0; blackPieces = 0;
        for (int r = 0; r < 10; r++) for (int c = 0; c < 9; c++) { if (board[r][c] > 0) redPieces++; else if (board[r][c] < 0) blackPieces++; }
        legalMoves.clear(); legalMoves.addAll(generateLegalMoves(board, redTurn));
    }

    public void update(float dt) {
        dt = Math.max(0f, Math.min(dt, 0.05f));
        if (animProgress < 1f) animProgress = Math.min(1f, animProgress + dt * 5.6f);
        checkPulse += dt * 4.2f; if (toastTimer > 0f) toastTimer = Math.max(0f, toastTimer - dt);
    }

    // ==================== WXF REPETITION, PERPETUAL CHECK & CHASE ARBITER ====================

    private static long computeHash(int[][] b, boolean redToMove) {
        long h = redToMove ? Z_RED_TURN : 0L;
        for (int r = 0; r < 10; r++) for (int c = 0; c < 9; c++) if (b[r][c] != 0) h ^= Z_PIECE[r][c][b[r][c] + 7];
        return h;
    }

    private static boolean boardsEqual(int[][] a, int[][] b) {
        for (int r = 0; r < 10; r++) for (int c = 0; c < 9; c++) if (a[r][c] != b[r][c]) return false;
        return true;
    }

    private static RepVerdict evaluateRepetition(List<HistoryEntry> hist) {
        int lastIdx = hist.size() - 1; if (lastIdx < 4) return new RepVerdict(1, 0, 0);
        HistoryEntry cur = hist.get(lastIdx); int count = 0, prevIdx = -1;
        for (int i = 0; i <= lastIdx; i++) {
            HistoryEntry e = hist.get(i);
            if (e.hash == cur.hash && e.redToMove == cur.redToMove && boardsEqual(e.bSnap, cur.bSnap)) { count++; if (i < lastIdx) prevIdx = i; }
        }
        if (count < 3 || prevIdx < 0) return new RepVerdict(count, 0, 0);

        boolean redAllChk = true, redAnyChk = false, blkAllChk = true, blkAnyChk = false, hasRed = false, hasBlk = false;
        int redCommonChase = ~0, blkCommonChase = ~0;
        for (int i = prevIdx + 1; i <= lastIdx; i++) {
            HistoryEntry e = hist.get(i);
            if (e.moverRed) { hasRed = true; redAllChk &= e.gaveCheck; redAnyChk |= e.gaveCheck; redCommonChase &= e.chasedMask; }
            else { hasBlk = true; blkAllChk &= e.gaveCheck; blkAnyChk |= e.gaveCheck; blkCommonChase &= e.chasedMask; }
        }
        int redRank = !hasRed ? 0 : (redAllChk ? 2 : ((!redAnyChk && redCommonChase != 0) ? 1 : 0));
        int blkRank = !hasBlk ? 0 : (blkAllChk ? 2 : ((!blkAnyChk && blkCommonChase != 0) ? 1 : 0));
        return new RepVerdict(count, redRank, blkRank);
    }

    private static int computeChasedMask(int[][] bBefore, int[][] idBefore, int[][] bAfter, int[][] idAfter, boolean moverRed, Move m) {
        int sign = moverRed ? 1 : -1, moverId = idAfter[m.tr][m.tc], mask = 0;
        for (int ar = 0; ar < 10; ar++) for (int ac = 0; ac < 9; ac++) {
            int ap = bAfter[ar][ac]; if (ap * sign <= 0) continue;
            int at = Math.abs(ap); if (at == 1 || at == 7) continue;
            int aId = idAfter[ar][ac]; boolean aMoved = (aId == moverId);
            for (int tr = 0; tr < 10; tr++) for (int tc = 0; tc < 9; tc++) {
                int tp = bAfter[tr][tc]; if (tp * sign >= 0) continue;
                int tt = Math.abs(tp); if (tt == 1 || (tt == 7 && !hasCrossedRiver(tr, !moverRed))) continue;
                int tId = idAfter[tr][tc]; if (tId < 0 || (mask & (1 << tId)) != 0) continue;
                if (!isIllegalChasePair(bAfter, ar, ac, tr, tc, moverRed)) continue;
                if (aMoved || !wasIllegalChaseByIds(bBefore, idBefore, aId, tId, moverRed)) mask |= (1 << tId);
            }
        }
        return mask;
    }

    private static boolean wasIllegalChaseByIds(int[][] b, int[][] idB, int aId, int tId, boolean moverRed) {
        int ar = -1, ac = -1, tr = -1, tc = -1;
        for (int r = 0; r < 10; r++) for (int c = 0; c < 9; c++) {
            if (idB[r][c] == aId) { ar = r; ac = c; } else if (idB[r][c] == tId) { tr = r; tc = c; }
        }
        return ar >= 0 && tr >= 0 && isIllegalChasePair(b, ar, ac, tr, tc, moverRed);
    }

    private static boolean isIllegalChasePair(int[][] b, int ar, int ac, int tr, int tc, boolean moverRed) {
        if (!canLegallyCapture(b, ar, ac, tr, tc, moverRed)) return false;
        int at = Math.abs(b[ar][ac]), tt = Math.abs(b[tr][tc]);
        if (tt == 5 && at != 5) return true;
        if (at == tt && canLegallyCapture(b, tr, tc, ar, ac, !moverRed) && countNonKPAttackers(b, tr, tc, moverRed) == 1) return false;
        return !hasRealRoot(b, ar, ac, tr, tc, moverRed);
    }

    private static int countNonKPAttackers(int[][] b, int tr, int tc, boolean attackerRed) {
        int sign = attackerRed ? 1 : -1, cnt = 0;
        for (int r = 0; r < 10; r++) for (int c = 0; c < 9; c++) {
            int p = b[r][c]; if (p * sign <= 0) continue;
            int t = Math.abs(p); if (t != 1 && t != 7 && canLegallyCapture(b, r, c, tr, tc, attackerRed)) cnt++;
        }
        return cnt;
    }

    private static boolean hasRealRoot(int[][] b, int ar, int ac, int tr, int tc, boolean attackerRed) {
        int savedTarget = b[tr][tc], attacker = b[ar][ac]; b[tr][tc] = attacker; b[ar][ac] = 0;
        boolean defenderRed = !attackerRed, rooted = false; int defSign = defenderRed ? 1 : -1;
        outer:
        for (int r = 0; r < 10; r++) for (int c = 0; c < 9; c++)
            if (b[r][c] * defSign > 0 && canLegallyCapture(b, r, c, tr, tc, defenderRed)) { rooted = true; break outer; }
        b[ar][ac] = attacker; b[tr][tc] = savedTarget; return rooted;
    }

    private static boolean canLegallyCapture(int[][] b, int fr, int fc, int tr, int tc, boolean moverRed) {
        if (!canPieceAttackSquare(b, fr, fc, tr, tc)) return false;
        int saved = b[tr][tc], mover = b[fr][fc]; b[tr][tc] = mover; b[fr][fc] = 0;
        boolean ok = !isGeneralInCheck(b, moverRed); b[fr][fc] = mover; b[tr][tc] = saved; return ok;
    }

    private static boolean canPieceAttackSquare(int[][] b, int fr, int fc, int tr, int tc) {
        if (fr == tr && fc == tc) return false;
        int p = b[fr][fc]; if (p == 0) return false;
        boolean red = p > 0; int t = Math.abs(p), dr = tr - fr, dc = tc - fc, adr = Math.abs(dr), adc = Math.abs(dc);
        if (t == 1) return inPalace(tr, tc, red) && adr + adc == 1;
        if (t == 2) return isPalaceDiagonal(tr, tc, red) && adr == 1 && adc == 1;
        if (t == 3) return (red ? (tr >= 5 && tr <= 9) : (tr >= 0 && tr <= 4)) && adr == 2 && adc == 2 && b[fr + dr / 2][fc + dc / 2] == 0;
        if (t == 4) return (adr == 2 && adc == 1 && b[fr + dr / 2][fc] == 0) || (adr == 1 && adc == 2 && b[fr][fc + dc / 2] == 0);
        if (t == 5) return (dr == 0 || dc == 0) && countBetween(b, fr, fc, tr, tc) == 0;
        if (t == 6) return (dr == 0 || dc == 0) && countBetween(b, fr, fc, tr, tc) == 1;
        return t == 7 && ((dc == 0 && dr == (red ? -1 : 1)) || (hasCrossedRiver(fr, red) && dr == 0 && adc == 1));
    }

    private static int countBetween(int[][] b, int fr, int fc, int tr, int tc) {
        int sr = Integer.compare(tr, fr), sc = Integer.compare(tc, fc), r = fr + sr, c = fc + sc, cnt = 0;
        while (r != tr || c != tc) { if (b[r][c] != 0) cnt++; r += sr; c += sc; }
        return cnt;
    }

    private static boolean isInsufficientMaterial(int[][] b) {
        int redAtk = 0, blkAtk = 0, cannons = 0, defenders = 0;
        for (int r = 0; r < 10; r++) for (int c = 0; c < 9; c++) {
            int p = b[r][c]; if (p == 0) continue; int t = Math.abs(p);
            if (t == 5 || t == 4 || t == 7) { if (p > 0) redAtk++; else blkAtk++; }
            else if (t == 6) cannons++; else if (t == 2 || t == 3) defenders++;
        }
        return (redAtk == 0 && blkAtk == 0 && cannons == 0) || (redAtk == 0 && blkAtk == 0 && cannons == 1 && defenders == 0);
    }

    // ==================== XIANGQI RULES & RULE-AWARE ALPHA-BETA AI ====================

    private void runComputerAsync(final int runId) {
        if (runId != sessionId.get() || gameOver || redTurn) { computerThinking = false; return; }
        final int[][] snap = copyBoard(board), idSnap = copyBoard(idBoard);
        final List<HistoryEntry> histSnap = new ArrayList<>(history);
        new Thread(() -> {
            Move best = null;
            try { best = findBestComputerMove(snap, idSnap, histSnap); } catch (Throwable ignored) {}
            final Move chosen = best;
            mainHandler.post(() -> {
                computerThinking = false;
                if (runId == sessionId.get() && !gameOver && !redTurn && chosen != null) executeMove(chosen);
                else callback.onRequestInvalidate();
            });
        }, "XiangQiComputerAI").start();
    }

    private static Move findBestComputerMove(int[][] b, int[][] idB, List<HistoryEntry> hist) {
        List<Move> moves = generateLegalMoves(b, false);
        if (moves.isEmpty()) return null; if (moves.size() == 1) return moves.get(0);
        moves.sort((a, c) -> Integer.compare(scoreMoveOrdering(b, c), scoreMoveOrdering(b, a)));
        Random r = new Random(); Move best = moves.get(0); int bestVal = Integer.MIN_VALUE, alpha = -1_000_000, beta = 1_000_000;
        for (Move m : moves) {
            RepVerdict rv = previewComputerRepetition(b, idB, hist, m);
            int saved = b[m.tr][m.tc]; b[m.tr][m.tc] = b[m.fr][m.fc]; b[m.fr][m.fc] = 0;
            int val;
            if (rv.count >= 4 && rv.blkRank > rv.redRank) val = -250_000;
            else if (rv.count >= 4 && rv.redRank > rv.blkRank) val = 90_000;
            else if (rv.count >= 4) val = 0;
            else { val = minimax(b, 2, alpha, beta, true) + r.nextInt(9) - 4; if (rv.count == 3 && rv.blkRank > rv.redRank) val -= 45_000; }
            b[m.fr][m.fc] = b[m.tr][m.tc]; b[m.tr][m.tc] = saved;
            if (val > bestVal) { bestVal = val; best = m; }
            alpha = Math.max(alpha, bestVal);
        }
        return best;
    }

    private static RepVerdict previewComputerRepetition(int[][] b, int[][] idB, List<HistoryEntry> hist, Move m) {
        int savedP = b[m.tr][m.tc], savedId = idB[m.tr][m.tc], moverP = b[m.fr][m.fc], moverId = idB[m.fr][m.fc];
        b[m.tr][m.tc] = moverP; b[m.fr][m.fc] = 0; idB[m.tr][m.tc] = moverId; idB[m.fr][m.fc] = -1;
        long nextHash = computeHash(b, true); boolean seen = false;
        for (int i = 0; i < hist.size(); i++) if (hist.get(i).hash == nextHash && hist.get(i).redToMove) { seen = true; break; }
        if (seen) {
            int[][] bAfter = copyBoard(b), idAfter = copyBoard(idB);
            b[m.fr][m.fc] = moverP; b[m.tr][m.tc] = savedP; idB[m.fr][m.fc] = moverId; idB[m.tr][m.tc] = savedId;
            boolean chk = isGeneralInCheck(bAfter, true);
            int cMask = chk ? 0 : computeChasedMask(b, idB, bAfter, idAfter, false, m);
            List<HistoryEntry> tmp = new ArrayList<>(hist);
            tmp.add(new HistoryEntry(nextHash, bAfter, idAfter, true, false, chk, cMask));
            return evaluateRepetition(tmp);
        }
        b[m.fr][m.fc] = moverP; b[m.tr][m.tc] = savedP; idB[m.fr][m.fc] = moverId; idB[m.tr][m.tc] = savedId;
        return new RepVerdict(1, 0, 0);
    }

    private static int scoreMoveOrdering(int[][] b, Move m) {
        int victim = Math.abs(b[m.tr][m.tc]), attacker = Math.abs(b[m.fr][m.fc]);
        return victim > 0 ? (PIECE_VALUES[victim] * 10 - PIECE_VALUES[attacker] + 1000) : 0;
    }

    private static int minimax(int[][] b, int depth, int alpha, int beta, boolean redToMove) {
        if (depth == 0) return evaluateBoard(b);
        List<Move> moves = generateLegalMoves(b, redToMove);
        if (moves.isEmpty()) return redToMove ? (80_000 + depth * 100) : (-80_000 - depth * 100);
        moves.sort((a, c) -> Integer.compare(scoreMoveOrdering(b, c), scoreMoveOrdering(b, a)));
        boolean max = !redToMove; int best = max ? -1_000_000 : 1_000_000;
        for (Move m : moves) {
            int saved = b[m.tr][m.tc]; b[m.tr][m.tc] = b[m.fr][m.fc]; b[m.fr][m.fc] = 0;
            int ev = minimax(b, depth - 1, alpha, beta, !redToMove);
            b[m.fr][m.fc] = b[m.tr][m.tc]; b[m.tr][m.tc] = saved;
            if (max) { if (ev > best) best = ev; if (ev > alpha) alpha = ev; } else { if (ev < best) best = ev; if (ev < beta) beta = ev; }
            if (beta <= alpha) break;
        }
        return best;
    }

    private static int evaluateBoard(int[][] b) {
        int score = 0;
        for (int r = 0; r < 10; r++) for (int c = 0; c < 9; c++) {
            int p = b[r][c]; if (p == 0) continue;
            int t = Math.abs(p), val = PIECE_VALUES[t], centerDist = Math.abs(c - 4); boolean isRed = p > 0;
            if (t == 7) { if (hasCrossedRiver(r, isRed)) val += 105 + (4 - centerDist) * 10; val += (isRed ? (6 - r) : (r - 3)) * 8; }
            else if (t == 4) val += (4 - centerDist) * 9 + (r >= 2 && r <= 7 ? 18 : 0);
            else if (t == 6) val += (4 - centerDist) * 11;
            else if (t == 5) val += (4 - centerDist) * 6 + (isRed ? (9 - r) : r) * 5;
            else if (t == 2) { if ((isRed && r == 8 && c == 4) || (!isRed && r == 1 && c == 4)) val += 22; }
            else if (t == 3 && c == 4) val += 18;
            score += isRed ? -val : val;
        }
        return score;
    }

    private static List<Move> generateLegalMoves(int[][] b, boolean red) {
        List<Move> pseudo = new ArrayList<>(); int sign = red ? 1 : -1;
        int[][] orth = {{-1,0},{1,0},{0,-1},{0,1}}, diag1 = {{-1,-1},{-1,1},{1,-1},{1,1}};
        int[][] horseMoves = {{-1,0,-2,-1},{-1,0,-2,1},{1,0,2,-1},{1,0,2,1},{0,-1,-1,-2},{0,-1,1,-2},{0,1,-1,2},{0,1,1,2}};
        for (int r = 0; r < 10; r++) for (int c = 0; c < 9; c++) {
            int p = b[r][c]; if (p * sign <= 0) continue; int t = Math.abs(p);
            if (t == 1) {
                for (int[] d : orth) { int nr = r + d[0], nc = c + d[1]; if (inPalace(nr, nc, red) && b[nr][nc] * sign <= 0) pseudo.add(new Move(r, c, nr, nc)); }
            } else if (t == 2) {
                for (int[] d : diag1) { int nr = r + d[0], nc = c + d[1]; if (isPalaceDiagonal(nr, nc, red) && b[nr][nc] * sign <= 0) pseudo.add(new Move(r, c, nr, nc)); }
            } else if (t == 3) {
                for (int[] d : diag1) {
                    int er = r + d[0], ec = c + d[1], nr = r + d[0] * 2, nc = c + d[1] * 2;
                    if ((red ? (nr >= 5 && nr <= 9) : (nr >= 0 && nr <= 4)) && nc >= 0 && nc < 9 && b[er][ec] == 0 && b[nr][nc] * sign <= 0) pseudo.add(new Move(r, c, nr, nc));
                }
            } else if (t == 4) {
                for (int[] hm : horseMoves) {
                    int lr = r + hm[0], lc = c + hm[1], nr = r + hm[2], nc = c + hm[3];
                    if (inBounds(nr, nc) && b[lr][lc] == 0 && b[nr][nc] * sign <= 0) pseudo.add(new Move(r, c, nr, nc));
                }
            } else if (t == 5) {
                for (int[] d : orth) {
                    int nr = r + d[0], nc = c + d[1];
                    while (inBounds(nr, nc)) {
                        if (b[nr][nc] == 0) pseudo.add(new Move(r, c, nr, nc));
                        else { if (b[nr][nc] * sign < 0) pseudo.add(new Move(r, c, nr, nc)); break; }
                        nr += d[0]; nc += d[1];
                    }
                }
            } else if (t == 6) {
                for (int[] d : orth) {
                    int nr = r + d[0], nc = c + d[1]; boolean jumped = false;
                    while (inBounds(nr, nc)) {
                        if (!jumped) { if (b[nr][nc] == 0) pseudo.add(new Move(r, c, nr, nc)); else jumped = true; }
                        else if (b[nr][nc] != 0) { if (b[nr][nc] * sign < 0) pseudo.add(new Move(r, c, nr, nc)); break; }
                        nr += d[0]; nc += d[1];
                    }
                }
            } else if (t == 7) {
                int nr = r + (red ? -1 : 1);
                if (inBounds(nr, c) && b[nr][c] * sign <= 0) pseudo.add(new Move(r, c, nr, c));
                if (hasCrossedRiver(r, red)) {
                    if (c - 1 >= 0 && b[r][c - 1] * sign <= 0) pseudo.add(new Move(r, c, r, c - 1));
                    if (c + 1 < 9 && b[r][c + 1] * sign <= 0) pseudo.add(new Move(r, c, r, c + 1));
                }
            }
        }
        List<Move> legal = new ArrayList<>();
        for (Move m : pseudo) {
            int saved = b[m.tr][m.tc]; b[m.tr][m.tc] = b[m.fr][m.fc]; b[m.fr][m.fc] = 0;
            if (!isGeneralInCheck(b, red)) legal.add(m);
            b[m.fr][m.fc] = b[m.tr][m.tc]; b[m.tr][m.tc] = saved;
        }
        return legal;
    }

    private static boolean isGeneralInCheck(int[][] b, boolean redGeneral) {
        int myGen = redGeneral ? 1 : -1, oppGen = -myGen, gr = -1, gc = -1;
        int rStart = redGeneral ? 7 : 0, rEnd = redGeneral ? 9 : 2;
        for (int r = rStart; r <= rEnd && gr < 0; r++) for (int c = 3; c <= 5; c++) if (b[r][c] == myGen) { gr = r; gc = c; break; }
        if (gr < 0) return true;
        int opp = redGeneral ? -1 : 1;
        for (int[] d : new int[][]{{-1,0},{1,0},{0,-1},{0,1}}) {
            int nr = gr + d[0], nc = gc + d[1], screens = 0;
            while (inBounds(nr, nc)) {
                int p = b[nr][nc];
                if (p != 0) { if (screens == 0) { if (p == opp * 5 || p == oppGen) return true; screens = 1; } else { if (p == opp * 6) return true; break; } }
                nr += d[0]; nc += d[1];
            }
        }
        for (int[] h : new int[][]{{-2,-1,-1,-1},{-2,1,-1,1},{2,-1,1,-1},{2,1,1,1},{-1,-2,-1,-1},{1,-2,1,-1},{-1,2,-1,1},{1,2,1,1}}) {
            int hr = gr + h[0], hc = gc + h[1], lr = gr + h[2], lc = gc + h[3];
            if (inBounds(hr, hc) && b[hr][hc] == opp * 4 && b[lr][lc] == 0) return true;
        }
        int enemyFwdFrom = redGeneral ? (gr - 1) : (gr + 1);
        if (inBounds(enemyFwdFrom, gc) && b[enemyFwdFrom][gc] == opp * 7) return true;
        return b[gr][gc - 1] == opp * 7 || b[gr][gc + 1] == opp * 7; // gc is strictly 3..5 inside the Palace
    }

    private static boolean inPalace(int r, int c, boolean red) { return c >= 3 && c <= 5 && (red ? (r >= 7 && r <= 9) : (r >= 0 && r <= 2)); }
    private static boolean isPalaceDiagonal(int r, int c, boolean red) {
        if (!inPalace(r, c, red)) return false; int centerR = red ? 8 : 1;
        return (r == centerR && c == 4) || (Math.abs(r - centerR) == 1 && Math.abs(c - 4) == 1);
    }
    private static boolean hasCrossedRiver(int r, boolean red) { return red ? (r <= 4) : (r >= 5); }
    private static boolean inBounds(int r, int c) { return r >= 0 && r < 10 && c >= 0 && c < 9; }
    private static int[][] copyBoard(int[][] src) { int[][] dst = new int[10][9]; for (int r = 0; r < 10; r++) System.arraycopy(src[r], 0, dst[r], 0, 9); return dst; }

    // ==================== REALISTIC HIGH-CONTRAST ROSEWOOD & GOLDEN CYPRESS BOARD ====================

    private void rebuildBoardCache(int wPx, int hPx) {
        Bitmap fresh = Bitmap.createBitmap(wPx, hPx, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(fresh);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), s = new Paint(Paint.ANTI_ALIAS_FLAG);
        s.setStyle(Paint.Style.STROKE); s.setStrokeCap(Paint.Cap.ROUND);

        float minDim = Math.min(wPx, hPx), outerRad = minDim * 0.048f, frame = minDim * 0.044f, innerRad = minDim * 0.020f;
        RectF full = new RectF(0f, 0f, wPx, hPx), play = new RectF(frame, frame, wPx - frame, hPx - frame);

        // 1. Hand-finished Rosewood outer frame
        p.setColor(Color.WHITE);
        p.setShader(new LinearGradient(0f, 0f, wPx, hPx, new int[]{0xFF6B351A, 0xFF421D0C, 0xFF240E05, 0xFF4E2310},
                new float[]{0f, 0.36f, 0.78f, 1f}, Shader.TileMode.CLAMP));
        c.drawRoundRect(full, outerRad, outerRad, p); p.setShader(null);

        p.setColor(0x1E140602);
        for (int i = 0; i < 36; i++) { float gy = (hPx / 36f) * i; c.drawRect(0f, gy, wPx, gy + Math.max(1f, hPx * 0.0024f), p); }

        s.setColor(0x77120602); s.setStrokeWidth(Math.max(1.2f, wPx * 0.003f));
        c.drawLine(outerRad * 0.4f, outerRad * 0.4f, play.left, play.top, s);
        c.drawLine(wPx - outerRad * 0.4f, outerRad * 0.4f, play.right, play.top, s);
        c.drawLine(outerRad * 0.4f, hPx - outerRad * 0.4f, play.left, play.bottom, s);
        c.drawLine(wPx - outerRad * 0.4f, hPx - outerRad * 0.4f, play.right, play.bottom, s);

        s.setColor(Color.WHITE);
        s.setShader(new LinearGradient(0f, 0f, wPx, hPx, 0x70EBBF8E, 0x800D0502, Shader.TileMode.CLAMP));
        s.setStrokeWidth(Math.max(2f, wPx * 0.0056f));
        float hs = s.getStrokeWidth() * 0.5f;
        c.drawRoundRect(new RectF(hs, hs, wPx - hs, hPx - hs), outerRad, outerRad, s); s.setShader(null);

        s.setColor(0xCCDDB872); s.setStrokeWidth(Math.max(1.3f, wPx * 0.0034f));
        float bi = wPx * 0.0042f;
        c.drawRoundRect(new RectF(play.left - bi, play.top - bi, play.right + bi, play.bottom + bi), innerRad + bi, innerRad + bi, s);

        // 2. Warm Golden Cypress playing surface (reset Paint alpha to 255 before gradient fill)
        p.setColor(Color.WHITE);
        p.setShader(new RadialGradient(play.centerX() - wPx * 0.10f, play.centerY() - hPx * 0.10f, Math.max(wPx, hPx) * 0.78f,
                new int[]{0xFFF9E9C4, 0xFFEFD29A, 0xFFDFB777}, new float[]{0f, 0.56f, 1f}, Shader.TileMode.CLAMP));
        c.drawRoundRect(play, innerRad, innerRad, p); p.setShader(null);

        c.save();
        Path clip = new Path(); clip.addRoundRect(play, innerRad, innerRad, Path.Direction.CW); c.clipPath(clip);

        // Delicate natural cypress grain fibers
        Random grng = new Random(8888L); Path gp = new Path();
        s.setColor(0x168A5925); s.setStrokeWidth(Math.max(1f, wPx * 0.0022f));
        for (int i = 0; i < 38; i++) {
            float gy = play.top + (play.height() / 38f) * (i + 0.35f), wv = (grng.nextFloat() - 0.5f) * play.width() * 0.032f;
            gp.reset(); gp.moveTo(play.left, gy); gp.quadTo(play.centerX(), gy + wv, play.right, gy - wv * 0.5f); c.drawPath(gp, s);
        }

        float padX = wPx * 0.088f, padY = hPx * 0.082f, step = Math.min((wPx - padX * 2f) / 8f, (hPx - padY * 2f) / 9f);
        float gL = wPx * 0.5f - step * 4f, gT = hPx * 0.5f - step * 4.5f, gR = gL + step * 8f, gB = gT + step * 9f;

        // Soft river tint band before gridlines so intersections stay razor-sharp
        p.setColor(0x162E6B80); c.drawRect(gL, gT + step * 4f, gR, gT + step * 5f, p);

        // 3. Crisp Engraved Gridlines, Double Outer Border, Palaces & Star Marks
        int lineInk = 0xFF231107;
        float outerLineW = Math.max(2.6f, wPx * 0.0065f), gridLineW = Math.max(1.9f, wPx * 0.0046f), starLineW = Math.max(1.7f, wPx * 0.0040f);
        float bOff = step * 0.095f;

        s.setColor(0x48FFF9EB); s.setStrokeWidth(gridLineW);
        for (int r = 0; r < 10; r++) { float ry = gT + r * step + 1.1f; c.drawLine(gL, ry, gR, ry, s); }
        for (int col = 0; col < 9; col++) {
            float cx = gL + col * step + 1.1f;
            if (col == 0 || col == 8) c.drawLine(cx, gT, cx, gB, s);
            else { c.drawLine(cx, gT, cx, gT + step * 4f, s); c.drawLine(cx, gT + step * 5f, cx, gB, s); }
        }

        s.setColor(lineInk); s.setStrokeWidth(outerLineW);
        c.drawRect(gL - bOff, gT - bOff, gR + bOff, gB + bOff, s);

        s.setStrokeWidth(gridLineW);
        for (int r = 0; r < 10; r++) { float ry = gT + r * step; c.drawLine(gL, ry, gR, ry, s); }
        for (int col = 0; col < 9; col++) {
            float cx = gL + col * step;
            if (col == 0 || col == 8) c.drawLine(cx, gT, cx, gB, s);
            else { c.drawLine(cx, gT, cx, gT + step * 4f, s); c.drawLine(cx, gT + step * 5f, cx, gB, s); }
        }
        c.drawLine(gL + step * 3f, gT, gL + step * 5f, gT + step * 2f, s);
        c.drawLine(gL + step * 5f, gT, gL + step * 3f, gT + step * 2f, s);
        c.drawLine(gL + step * 3f, gT + step * 7f, gL + step * 5f, gT + step * 9f, s);
        c.drawLine(gL + step * 5f, gT + step * 7f, gL + step * 3f, gT + step * 9f, s);

        s.setStrokeWidth(starLineW);
        int[][] stars = {{2,1},{2,7},{7,1},{7,7},{3,0},{3,2},{3,4},{3,6},{3,8},{6,0},{6,2},{6,4},{6,6},{6,8}};
        for (int[] st : stars) drawStarMark(c, s, gL + st[1] * step, gT + st[0] * step, step, st[1] > 0, st[1] < 8);

        Paint rp = new Paint(Paint.ANTI_ALIAS_FLAG);
        rp.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD)); rp.setTextAlign(Paint.Align.CENTER);
        rp.setTextSize(step * 0.56f);
        float riverY = gT + step * 4.5f - (rp.descent() + rp.ascent()) * 0.5f;
        rp.setColor(0x66FFF8E6);
        c.drawText("楚 河", gL + step * 2.0f + 1.2f, riverY + 1.2f, rp); c.drawText("漢 界", gL + step * 6.0f + 1.2f, riverY + 1.2f, rp);
        rp.setColor(0xE82A1408);
        c.drawText("楚 河", gL + step * 2.0f, riverY, rp); c.drawText("漢 界", gL + step * 6.0f, riverY, rp);

        float sh = step * 0.28f; p.setColor(Color.WHITE);
        p.setShader(new LinearGradient(play.left, play.top, play.left, play.top + sh, 0x3E000000, 0x00000000, Shader.TileMode.CLAMP));
        c.drawRect(play.left, play.top, play.right, play.top + sh, p);
        p.setShader(new LinearGradient(play.left, play.top, play.left + sh, play.top, 0x2E000000, 0x00000000, Shader.TileMode.CLAMP));
        c.drawRect(play.left, play.top, play.left + sh, play.bottom, p);
        p.setShader(null); c.restore();

        s.setColor(0xFF210E05); s.setStrokeWidth(Math.max(1.8f, wPx * 0.0046f));
        c.drawRoundRect(play, innerRad, innerRad, s);

        Bitmap old = boardCache; boardCache = fresh; cachedBoardW = wPx; cachedBoardH = hPx;
        if (old != null && !old.isRecycled()) old.recycle();
    }

    private static void drawStarMark(Canvas c, Paint s, float cx, float cy, float step, boolean leftSide, boolean rightSide) {
        float g = step * 0.095f, len = step * 0.20f;
        if (leftSide) {
            c.drawLine(cx - g - len, cy - g, cx - g, cy - g, s); c.drawLine(cx - g, cy - g, cx - g, cy - g - len, s);
            c.drawLine(cx - g - len, cy + g, cx - g, cy + g, s); c.drawLine(cx - g, cy + g, cx - g, cy + g + len, s);
        }
        if (rightSide) {
            c.drawLine(cx + g + len, cy - g, cx + g, cy - g, s); c.drawLine(cx + g, cy - g, cx + g, cy - g - len, s);
            c.drawLine(cx + g + len, cy + g, cx + g, cy + g, s); c.drawLine(cx + g, cy + g, cx + g, cy + g + len, s);
        }
    }

    // ==================== REALISTIC 3D LATHE-TURNED XIANGQI DISC CACHES ====================

    private void rebuildPieceCaches(int bmpSz) {
        cachedPiecePx = bmpSz;
        for (int code = -7; code <= 7; code++) {
            int idx = code + 7; Bitmap old = pieceCache[idx];
            if (code == 0) { pieceCache[idx] = null; }
            else {
                Bitmap bmp = Bitmap.createBitmap(bmpSz, bmpSz, Bitmap.Config.ARGB_8888);
                drawRealisticPieceDisc(new Canvas(bmp), code, bmpSz * 0.5f, bmpSz * 0.5f, bmpSz * 0.43f);
                pieceCache[idx] = bmp;
            }
            if (old != null && !old.isRecycled()) old.recycle();
        }
    }

    private static void drawRealisticPieceDisc(Canvas c, int code, float cx, float cy, float r) {
        boolean isRed = code > 0; int type = Math.abs(code);
        Paint f = new Paint(Paint.ANTI_ALIAS_FLAG), s = new Paint(Paint.ANTI_ALIAS_FLAG);
        s.setStyle(Paint.Style.STROKE); s.setStrokeCap(Paint.Cap.ROUND);

        float thick = r * 0.14f, topY = cy - thick * 0.25f;
        f.setColor(isRed ? 0xFF7B4A23 : 0xFF5E3F24); c.drawCircle(cx, cy + thick, r * 0.99f, f);

        f.setColor(Color.WHITE);
        f.setShader(new RadialGradient(cx - r * 0.30f, topY - r * 0.30f, r * 1.48f,
                isRed ? new int[]{0xFFFFFBF0, 0xFFF5E3BD, 0xFFD5B17A} : new int[]{0xFFFAF6EC, 0xFFEDE0C4, 0xFFC8AE82},
                new float[]{0f, 0.54f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(cx, topY, r, f); f.setShader(null);

        int inkCol = isRed ? 0xFFB91C1C : 0xFF132620;
        s.setColor(inkCol); s.setStrokeWidth(Math.max(1.2f, r * 0.085f)); c.drawCircle(cx, topY, r * 0.80f, s);
        s.setColor(0x55FFFFFF); s.setStrokeWidth(Math.max(0.8f, r * 0.045f)); c.drawCircle(cx - r * 0.02f, topY - r * 0.02f, r * 0.72f, s);
        s.setColor(0x88FFFFFF); s.setStrokeWidth(Math.max(0.9f, r * 0.05f));
        c.drawArc(new RectF(cx - r * 0.88f, topY - r * 0.88f, cx + r * 0.88f, topY + r * 0.88f), 198f, 68f, false, s);
        s.setColor(0xFF5A371A); s.setStrokeWidth(Math.max(1.0f, r * 0.06f)); c.drawCircle(cx, topY, r * 0.97f, s);

        String glyph = isRed ? RED_GLYPHS[type] : BLK_GLYPHS[type];
        Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        tp.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD)); tp.setTextAlign(Paint.Align.CENTER); tp.setTextSize(r * 1.12f);
        float baseY = topY - (tp.descent() + tp.ascent()) * 0.5f;
        tp.setColor(0x66FFFFFF); c.drawText(glyph, cx + r * 0.03f, baseY + r * 0.03f, tp);
        tp.setColor(inkCol); c.drawText(glyph, cx, baseY, tp);
    }

    // ==================== MAIN GAME RENDERING ====================

    public void draw(Canvas c) {
        if (boardRect.width() <= 1f || boardRect.height() <= 1f || cellStep <= 0f) return;
        paint.setColor(themeMode == 0 ? 0x35000000 : 0x55000000);
        tmpRect.set(boardRect.left + 4f * dp, boardRect.top + 8f * dp, boardRect.right + 4f * dp, boardRect.bottom + 10f * dp);
        float rad = Math.min(boardRect.width(), boardRect.height()) * 0.048f;
        c.drawRoundRect(tmpRect, rad, rad, paint);

        Bitmap bc = boardCache;
        if (bc != null && !bc.isRecycled()) { srcRect.set(0, 0, bc.getWidth(), bc.getHeight()); c.drawBitmap(bc, srcRect, boardRect, bmpPaint); }

        if (inBounds(lastFR, lastFC)) {
            drawCornerBracket(c, gridLeft + lastFC * cellStep, gridTop + lastFR * cellStep);
            drawCornerBracket(c, gridLeft + lastTC * cellStep, gridTop + lastTR * cellStep);
        }

        boolean rChk = isGeneralInCheck(board, true), bChk = isGeneralInCheck(board, false);
        if (rChk || bChk) {
            int gCode = rChk ? 1 : -1;
            for (int r = 0; r < 10; r++) for (int col = 3; col <= 5; col++) if (board[r][col] == gCode) {
                float gx = gridLeft + col * cellStep, gy = gridTop + r * cellStep;
                int alpha = (int) (175 + Math.sin(checkPulse) * 45);
                paint.setColor(Color.WHITE);
                paint.setShader(new RadialGradient(gx, gy, cellStep * 0.62f, (alpha << 24) | 0x00FF243B, 0x00FF243B, Shader.TileMode.CLAMP));
                c.drawCircle(gx, gy, cellStep * 0.62f, paint); paint.setShader(null);
            }
        }

        if (inBounds(selR, selC)) {
            float sx = gridLeft + selC * cellStep, sy = gridTop + selR * cellStep;
            paint.setColor(0x4434D399); c.drawCircle(sx, sy, cellStep * 0.50f, paint);
            strokePaint.setColor(0xDD34D399); strokePaint.setStrokeWidth(2.4f * dp); c.drawCircle(sx, sy, cellStep * 0.49f, strokePaint);
        }

        if (!gameOver && !computerThinking && (redTurn || !vsComputer)) {
            for (int i = 0; i < selectedMoves.size(); i++) {
                Move m = selectedMoves.get(i);
                float mx = gridLeft + m.tc * cellStep, my = gridTop + m.tr * cellStep;
                if (board[m.tr][m.tc] != 0) {
                    strokePaint.setColor(0xDD22C55E); strokePaint.setStrokeWidth(2.8f * dp); c.drawCircle(mx, my, cellStep * 0.47f, strokePaint);
                } else {
                    paint.setColor(0x45000000); c.drawCircle(mx + dp, my + dp, cellStep * 0.16f, paint);
                    paint.setColor(0xEE18C935); c.drawCircle(mx, my, cellStep * 0.15f, paint);
                }
            }
        }

        for (int r = 0; r < 10; r++) for (int col = 0; col < 9; col++) {
            int p = board[r][col];
            if (p == 0 || (animProgress < 1f && r == animTR && col == animTC)) continue;
            drawPieceAt(c, p, gridLeft + col * cellStep, gridTop + r * cellStep, 0f);
        }

        if (animProgress < 1f && animPiece != 0) {
            float inv = 1f - animProgress, ease = 1f - inv * inv * inv, lift = (float) Math.sin(animProgress * Math.PI);
            drawPieceAt(c, animPiece, gridLeft + (animFC + (animTC - animFC) * ease) * cellStep,
                    gridTop + (animFR + (animTR - animFR) * ease) * cellStep, lift);
        }

        drawScoreboardPill(c);

        if (toastTimer > 0f && !toastText.isEmpty()) {
            textPaint.setTextAlign(Paint.Align.CENTER); textPaint.setTextSize(12f * dp);
            float tw = Math.min(boardRect.width() - 20f * dp, textPaint.measureText(toastText) + 26f * dp);
            tmpRect.set(boardRect.centerX() - tw * 0.5f, boardRect.top + 10f * dp, boardRect.centerX() + tw * 0.5f, boardRect.top + 38f * dp);
            paint.setColor(colToastBg); c.drawRoundRect(tmpRect, 14f * dp, 14f * dp, paint);
            textPaint.setColor(colToastText); c.drawText(toastText, tmpRect.centerX(), tmpRect.centerY() + 4.3f * dp, textPaint);
        }
    }

    private void drawCornerBracket(Canvas c, float cx, float cy) {
        float h = cellStep * 0.44f, l = cellStep * 0.16f;
        strokePaint.setColor(0xCCF59E0B); strokePaint.setStrokeWidth(2.2f * dp);
        c.drawLine(cx - h, cy - h + l, cx - h, cy - h, strokePaint); c.drawLine(cx - h, cy - h, cx - h + l, cy - h, strokePaint);
        c.drawLine(cx + h - l, cy - h, cx + h, cy - h, strokePaint); c.drawLine(cx + h, cy - h, cx + h, cy - h + l, strokePaint);
        c.drawLine(cx - h, cy + h - l, cx - h, cy + h, strokePaint); c.drawLine(cx - h, cy + h, cx - h + l, cy + h, strokePaint);
        c.drawLine(cx + h - l, cy + h, cx + h, cy + h, strokePaint); c.drawLine(cx + h, cy + h, cx + h, cy + h - l, strokePaint);
    }

    private void drawPieceAt(Canvas c, int code, float cx, float cy, float lift) {
        float shOffX = cellStep * (0.05f + lift * 0.08f), shOffY = cellStep * (0.09f + lift * 0.11f);
        paint.setColor(lift > 0.02f ? 0x3C000000 : 0x5C000000);
        tmpRect.set(cx - cellStep * 0.41f + shOffX, cy - cellStep * 0.38f + shOffY, cx + cellStep * 0.41f + shOffX, cy + cellStep * 0.44f + shOffY);
        c.drawOval(tmpRect, paint);

        Bitmap bmp = pieceCache[code + 7];
        if (bmp != null && !bmp.isRecycled()) {
            float half = cellStep * (0.49f + lift * 0.06f), liftY = lift * cellStep * 0.16f;
            tmpRect.set(cx - half, cy - half - liftY, cx + half, cy + half - liftY);
            srcRect.set(0, 0, bmp.getWidth(), bmp.getHeight()); c.drawBitmap(bmp, srcRect, tmpRect, bmpPaint);
        }
    }

    private void drawScoreboardPill(Canvas c) {
        if (scoreRect.width() <= 1f || scoreRect.height() <= 1f) return;
        float rad = scoreRect.height() * 0.5f;
        paint.setColor(colCard); c.drawRoundRect(scoreRect, rad, rad, paint);
        strokePaint.setColor(colCardBorder); strokePaint.setStrokeWidth(1.4f * dp); c.drawRoundRect(scoreRect, rad, rad, strokePaint);

        float pad = 5f * dp, halfW = (scoreRect.width() - pad * 3f) * 0.5f;
        RectF leftBox = new RectF(scoreRect.left + pad, scoreRect.top + pad, scoreRect.left + pad + halfW, scoreRect.bottom - pad);
        RectF rightBox = new RectF(leftBox.right + pad, scoreRect.top + pad, scoreRect.right - pad, scoreRect.bottom - pad);
        float subRad = leftBox.height() * 0.5f;

        if (!gameOver) {
            RectF active = redTurn ? leftBox : rightBox;
            paint.setColor(themeMode == 0 ? colPillTile : colDarkPill); c.drawRoundRect(active, subRad, subRad, paint);
            strokePaint.setColor(redTurn ? 0x99DC2626 : 0x994B89F5); strokePaint.setStrokeWidth(1.5f * dp); c.drawRoundRect(active, subRad, subRad, strokePaint);
        }

        float discR = Math.min(13f * dp, leftBox.height() * 0.36f);
        drawRealisticPieceDisc(c, 1, leftBox.left + discR + 9f * dp, leftBox.centerY(), discR);
        textPaint.setTextAlign(Paint.Align.LEFT); textPaint.setTextSize(13f * dp); textPaint.setColor(redTurn ? colTextPrimary : colTextSecondary);
        c.drawText("Red", leftBox.left + discR * 2f + 15f * dp, leftBox.centerY() + 4.5f * dp, textPaint);
        textPaint.setTextAlign(Paint.Align.RIGHT); textPaint.setTextSize(16f * dp); textPaint.setColor(colTextPrimary);
        c.drawText(String.valueOf(redPieces), leftBox.right - 12f * dp, leftBox.centerY() + 5.5f * dp, textPaint);

        drawRealisticPieceDisc(c, -1, rightBox.right - discR - 9f * dp, rightBox.centerY(), discR);
        textPaint.setTextAlign(Paint.Align.LEFT); textPaint.setTextSize(16f * dp); textPaint.setColor(colTextPrimary);
        c.drawText(String.valueOf(blackPieces), rightBox.left + 12f * dp, rightBox.centerY() + 5.5f * dp, textPaint);
        textPaint.setTextAlign(Paint.Align.RIGHT); textPaint.setTextSize(13f * dp); textPaint.setColor(!redTurn ? colTextPrimary : colTextSecondary);
        c.drawText(vsComputer ? "Comp" : "Black", rightBox.right - discR * 2f - 15f * dp, rightBox.centerY() + 4.5f * dp, textPaint);
    }

    public static void drawMiniPreview(Canvas c, RectF r, float dp) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), s = new Paint(Paint.ANTI_ALIAS_FLAG); s.setStyle(Paint.Style.STROKE);
        p.setColor(Color.WHITE);
        p.setShader(new LinearGradient(r.left, r.top, r.right, r.bottom, 0xFF6B351A, 0xFF240E05, Shader.TileMode.CLAMP));
        c.drawRoundRect(r, 14f * dp, 14f * dp, p); p.setShader(null);

        float ins = r.width() * 0.085f; RectF play = new RectF(r.left + ins, r.top + ins, r.right - ins, r.bottom - ins);
        p.setColor(Color.WHITE);
        p.setShader(new RadialGradient(play.centerX(), play.centerY(), play.width() * 0.72f, 0xFFF9E9C4, 0xFFDFB777, Shader.TileMode.CLAMP));
        c.drawRoundRect(play, 8f * dp, 8f * dp, p); p.setShader(null);

        float gPad = play.width() * 0.12f, gL = play.left + gPad, gT = play.top + gPad;
        float gW = play.width() - gPad * 2f, gH = play.height() - gPad * 2f, sx = gW / 4f, sy = gH / 4f;
        p.setColor(0x182E6B80); c.drawRect(gL, gT + sy * 1.5f, gL + gW, gT + sy * 2.5f, p);

        s.setColor(0xEE231107); s.setStrokeWidth(1.3f * dp);
        for (int i = 0; i <= 4; i++) {
            float rx = gL + i * sx, ry = gT + i * sy;
            c.drawLine(gL, ry, gL + gW, ry, s);
            if (i == 0 || i == 4) c.drawLine(rx, gT, rx, gT + gH, s);
            else { c.drawLine(rx, gT, rx, gT + sy * 1.5f, s); c.drawLine(rx, gT + sy * 2.5f, rx, gT + gH, s); }
        }
        c.drawLine(gL + sx, gT, gL + sx * 3f, gT + sy * 1.5f, s); c.drawLine(gL + sx * 3f, gT, gL + sx, gT + sy * 1.5f, s);

        float dr = play.width() * 0.185f;
        float x1 = play.left + play.width() * 0.32f, y1 = play.top + play.height() * 0.30f;
        float x2 = play.left + play.width() * 0.68f, y2 = play.top + play.height() * 0.70f;
        p.setColor(0x4C000000);
        c.drawCircle(x1 + 1.2f * dp, y1 + 1.8f * dp, dr, p); c.drawCircle(x2 + 1.2f * dp, y2 + 1.8f * dp, dr, p);
        drawRealisticPieceDisc(c, -1, x1, y1, dr); drawRealisticPieceDisc(c, 1, x2, y2, dr);

        s.setColor(0xAADDB872); s.setStrokeWidth(dp);
        c.drawRoundRect(new RectF(play.left - dp, play.top - dp, play.right + dp, play.bottom + dp), 9f * dp, 9f * dp, s);
    }
}