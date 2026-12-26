package com.abhinav.ownapp;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;

import java.util.Random;

/** Standalone Customizable XOX (Tic-Tac-Toe) Engine & Renderer with Staged Mark + Cross-Line End Sequence. */
@SuppressWarnings("SpellCheckingInspection")
public class XoxGameEngine {

    public interface Callback {
        void onPlayPop(); void onPlayWin(); void onVibrate(int ms);
        void onSpawnParticles(float x, float y, int color);
        void onGameOver(String title, String scoreText, boolean victory); void onRequestInvalidate();
    }

    private static final int COL_NAVY_ICON = 0xFF151C2C, COL_MARK_X = 0xFFFF5C77, COL_MARK_O = 0xFF38BDF8, COL_WIN_GOLD = 0xFFFACC15;
    private static final int[][] DIRS = {{0, 1}, {1, 0}, {1, 1}, {1, -1}};

    private final float dp; private final Callback callback;
    private final Random rng = new Random(); private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private int themeMode = 1, colCard = 0xFF242730, colCardBorder = 0xFF333846, colCell = 0xFF181B24;
    private int colDarkPill = 0xFF171A22, colDarkPillText = Color.WHITE, colPillTile = 0xFFDCE4FF;

    private final RectF boardRect = new RectF(), tmpRect = new RectF();
    private final RectF gridMinusRect = new RectF(), gridPlusRect = new RectF(), winMinusRect = new RectF(), winPlusRect = new RectF();

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG), strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG), textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private int gridSize = 3, winLen = 3, scoreX, scoreO, draws, sessionId;
    private int winR1 = -1, winC1 = -1, winR2 = -1, winC2 = -1, lastR = -1, lastC = -1;
    private final int[][] grid = new int[8][8]; private final float[][] cellAnim = new float[8][8];
    private float winLineAnim, endHoldTimer;
    private boolean vsComputer = true, xTurn = true, computerThinking, gameOver;

    // Staged end-of-game state so Game Over only fires AFTER the final mark pops in & strike line crosses fully
    private boolean pendingEnd, pendingWin, pendingVictory, winBurstFired;
    private int pendingMark; private String pendingTitle = "", pendingScore = "";

    public XoxGameEngine(float dp, Callback callback) {
        this.dp = dp; this.callback = callback;
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setStrokeCap(Paint.Cap.ROUND); strokePaint.setStrokeJoin(Paint.Join.ROUND);
        textPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
    }

    public void setThemeColors(int themeMode, int card, int border, int cell, int darkPill, int darkPillText, int pillTile) {
        this.themeMode = themeMode; this.colCard = card; this.colCardBorder = border; this.colCell = cell;
        this.colDarkPill = darkPill; this.colDarkPillText = darkPillText; this.colPillTile = pillTile;
    }

    public void setVsComputer(boolean vsComputer) { this.vsComputer = vsComputer; }

    public void setLayout(RectF board, RectF gridMinus, RectF gridPlus, RectF winMinus, RectF winPlus) {
        boardRect.set(board); gridMinusRect.set(gridMinus); gridPlusRect.set(gridPlus); winMinusRect.set(winMinus); winPlusRect.set(winPlus);
    }

    public int getGridSize() { return gridSize; }
    public int getWinLen() { return winLen; }

    public void changeGridSize(int delta, boolean restartIfActive) {
        int next = Math.max(3, Math.min(8, gridSize + delta)); if (next == gridSize) return;
        gridSize = next;
        if (gridSize == 3) winLen = 3;
        else if (winLen > Math.min(5, gridSize)) winLen = Math.min(5, gridSize);
        else if (winLen < 4 && delta > 0) winLen = 4;
        callback.onVibrate(16); callback.onPlayPop();
        if (restartIfActive) start(false); else callback.onRequestInvalidate();
    }

    public void changeWinLen(int delta, boolean restartIfActive) {
        int next = Math.max(3, Math.min(Math.min(5, gridSize), winLen + delta)); if (next == winLen) return;
        winLen = next; callback.onVibrate(16); callback.onPlayPop();
        if (restartIfActive) start(false); else callback.onRequestInvalidate();
    }

    public void start(boolean resetScores) {
        sessionId++; mainHandler.removeCallbacksAndMessages(null);
        gameOver = false; xTurn = true; computerThinking = false;
        pendingEnd = false; pendingWin = false; winBurstFired = false; endHoldTimer = 0f;
        winR1 = winC1 = winR2 = winC2 = lastR = lastC = -1; winLineAnim = 0f;
        if (resetScores) { scoreX = 0; scoreO = 0; draws = 0; }
        for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) { grid[r][c] = 0; cellAnim[r][c] = 0f; }
        callback.onRequestInvalidate();
    }

    public void cancelPending() {
        sessionId++; computerThinking = false; pendingEnd = false; pendingWin = false; winBurstFired = false; endHoldTimer = 0f;
        mainHandler.removeCallbacksAndMessages(null);
    }

    public void release() { cancelPending(); }

    public String getHudStatusText() {
        if (computerThinking) return "Computer Thinking...";
        return (xTurn ? "X's Turn" : (vsComputer ? "Computer's Turn" : "O's Turn")) + "  •  " + gridSize + "×" + gridSize;
    }

    // ==================== INPUT & GAMEPLAY ====================

    public void handleTouch(float x, float y) {
        if (isNear(gridMinusRect, x, y, 8f * dp)) { changeGridSize(-1, true); return; }
        if (isNear(gridPlusRect, x, y, 8f * dp)) { changeGridSize(1, true); return; }
        if (isNear(winMinusRect, x, y, 8f * dp)) { changeWinLen(-1, true); return; }
        if (isNear(winPlusRect, x, y, 8f * dp)) { changeWinLen(1, true); return; }

        if (gameOver || computerThinking || !boardRect.contains(x, y) || boardRect.width() <= 1f) return;
        float pad = 12f * dp, cell = (boardRect.width() - pad * 2f) / gridSize; if (cell <= 0f) return;
        int col = (int) ((x - (boardRect.left + pad)) / cell), row = (int) ((y - (boardRect.top + pad)) / cell);
        if (row >= 0 && row < gridSize && col >= 0 && col < gridSize && grid[row][col] == 0) placeMark(row, col);
    }

    private void placeMark(int row, int col) {
        int mark = xTurn ? 1 : 2;
        grid[row][col] = mark; cellAnim[row][col] = 0.01f; lastR = row; lastC = col;
        callback.onPlayPop(); callback.onVibrate(16);

        if (checkWin(mark, true)) {
            if (mark == 1) scoreX++; else scoreO++;
            gameOver = true; winLineAnim = 0f; winBurstFired = false;
            pendingEnd = true; pendingWin = true; pendingMark = mark;
            pendingTitle = mark == 1 ? "X Wins!" : (vsComputer ? "Computer Wins!" : "O Wins!");
            pendingScore = "X: " + scoreX + "   •   O: " + scoreO + "   •   Draw: " + draws;
            pendingVictory = mark == 1 || !vsComputer;
            endHoldTimer = 0.34f; // Brief hold AFTER strike line finishes crossing
            callback.onRequestInvalidate();
            return;
        }

        if (isBoardFull()) {
            draws++; gameOver = true;
            pendingEnd = true; pendingWin = false; pendingTitle = "Draw!";
            pendingScore = "X: " + scoreX + "   •   O: " + scoreO + "   •   Draw: " + draws;
            pendingVictory = false; endHoldTimer = 0.28f;
            callback.onRequestInvalidate();
            return;
        }

        xTurn = !xTurn;
        if (vsComputer && !xTurn) {
            computerThinking = true; final int runId = sessionId;
            mainHandler.postDelayed(() -> {
                computerThinking = false;
                if (runId == sessionId && !gameOver && !xTurn) {
                    int[] mv = findBestComputerMove();
                    if (mv != null) placeMark(mv[0], mv[1]);
                    callback.onRequestInvalidate();
                }
            }, 280);
        }
    }

    private void spawnWinBurst(int mark) {
        if (winR1 < 0) return;
        float pad = 12f * dp, cell = (boardRect.width() - pad * 2f) / gridSize;
        float midX = boardRect.left + pad + (winC1 + winC2 + 1f) * 0.5f * cell;
        float midY = boardRect.top + pad + (winR1 + winR2 + 1f) * 0.5f * cell;
        callback.onSpawnParticles(midX, midY, mark == 1 ? COL_MARK_X : COL_MARK_O);
    }

    public void update(float dt) {
        dt = Math.max(0f, Math.min(dt, 0.05f));
        boolean dirty = false;
        for (int r = 0; r < gridSize; r++) for (int c = 0; c < gridSize; c++) {
            if (cellAnim[r][c] > 0f && cellAnim[r][c] < 1f) {
                cellAnim[r][c] = Math.min(1f, cellAnim[r][c] + dt * 6.4f); dirty = true;
            }
        }

        if (pendingEnd) {
            dirty = true;
            boolean lastMarkSettled = (lastR < 0 || lastC < 0 || cellAnim[lastR][lastC] >= 0.92f);
            if (pendingWin) {
                if (lastMarkSettled) {
                    if (winLineAnim < 1f) {
                        winLineAnim = Math.min(1f, winLineAnim + dt * 3.2f);
                        if (winLineAnim >= 1f && !winBurstFired) {
                            winBurstFired = true; spawnWinBurst(pendingMark); callback.onPlayWin(); callback.onVibrate(28);
                        }
                    } else {
                        endHoldTimer -= dt;
                        if (endHoldTimer <= 0f) {
                            pendingEnd = false; callback.onGameOver(pendingTitle, pendingScore, pendingVictory);
                        }
                    }
                }
            } else if (lastMarkSettled) {
                endHoldTimer -= dt;
                if (endHoldTimer <= 0f) {
                    pendingEnd = false; callback.onGameOver(pendingTitle, pendingScore, false);
                }
            }
        }
        if (dirty) callback.onRequestInvalidate();
    }

    // ==================== WIN CHECK & COMPUTER AI ====================

    private boolean checkWin(int mark, boolean recordLine) {
        for (int r = 0; r < gridSize; r++) for (int c = 0; c < gridSize; c++) {
            if (grid[r][c] != mark) continue;
            for (int[] d : DIRS) {
                int er = r + d[0] * (winLen - 1), ec = c + d[1] * (winLen - 1);
                if (er < 0 || er >= gridSize || ec < 0 || ec >= gridSize) continue;
                boolean ok = true;
                for (int k = 1; k < winLen; k++) if (grid[r + d[0] * k][c + d[1] * k] != mark) { ok = false; break; }
                if (ok) { if (recordLine) { winR1 = r; winC1 = c; winR2 = er; winC2 = ec; } return true; }
            }
        }
        return false;
    }

    private boolean isBoardFull() {
        for (int r = 0; r < gridSize; r++) for (int c = 0; c < gridSize; c++) if (grid[r][c] == 0) return false;
        return true;
    }

    private int[] findBestComputerMove() {
        for (int m = 2; m >= 1; m--) for (int r = 0; r < gridSize; r++) for (int c = 0; c < gridSize; c++) {
            if (grid[r][c] != 0) continue;
            grid[r][c] = m; boolean win = checkWin(m, false); grid[r][c] = 0;
            if (win) return new int[]{r, c};
        }
        if (gridSize == 3) {
            int bestSc = Integer.MIN_VALUE; int[] best = null;
            for (int r = 0; r < 3; r++) for (int c = 0; c < 3; c++) {
                if (grid[r][c] != 0) continue;
                grid[r][c] = 2; int sc = minimax3(false, 0); grid[r][c] = 0;
                if (sc > bestSc) { bestSc = sc; best = new int[]{r, c}; }
            }
            if (best != null) return best;
        }
        int bestVal = Integer.MIN_VALUE; int[] best = null; float mid = (gridSize - 1) * 0.5f;
        for (int r = 0; r < gridSize; r++) for (int c = 0; c < gridSize; c++) {
            if (grid[r][c] != 0) continue;
            int v = scoreCell(r, c, 2) * 12 + scoreCell(r, c, 1) * 10 - (int) ((Math.abs(r - mid) + Math.abs(c - mid)) * 4f) + rng.nextInt(5);
            if (v > bestVal) { bestVal = v; best = new int[]{r, c}; }
        }
        return best;
    }

    private int minimax3(boolean isO, int depth) {
        if (checkWin(2, false)) return 10 - depth; if (checkWin(1, false)) return depth - 10; if (isBoardFull()) return 0;
        int best = isO ? Integer.MIN_VALUE : Integer.MAX_VALUE;
        for (int r = 0; r < 3; r++) for (int c = 0; c < 3; c++) {
            if (grid[r][c] != 0) continue;
            grid[r][c] = isO ? 2 : 1; int sc = minimax3(!isO, depth + 1); grid[r][c] = 0;
            best = isO ? Math.max(best, sc) : Math.min(best, sc);
        }
        return best;
    }

    private int scoreCell(int r, int c, int mark) {
        int score = 0;
        for (int[] d : DIRS) {
            int cnt = 1, open = 0;
            for (int s = -1; s <= 1; s += 2) {
                int nr = r + d[0] * s, nc = c + d[1] * s;
                while (nr >= 0 && nr < gridSize && nc >= 0 && nc < gridSize && grid[nr][nc] == mark) { cnt++; nr += d[0] * s; nc += d[1] * s; }
                if (nr >= 0 && nr < gridSize && nc >= 0 && nc < gridSize && grid[nr][nc] == 0) open++;
            }
            if (cnt >= winLen) score += 500; else if (cnt == winLen - 1 && open > 0) score += 60 * open;
            else if (cnt >= 2 && open > 0) score += cnt * cnt * open * 4;
        }
        return score;
    }

    private static boolean isNear(RectF r, float x, float y, float pad) {
        return x >= r.left - pad && x <= r.right + pad && y >= r.top - pad && y <= r.bottom + pad;
    }

    // ==================== RENDERING ====================

    public void draw(Canvas c) {
        if (boardRect.width() <= 1f || boardRect.height() <= 1f) return;
        paint.setColor(colCard); c.drawRoundRect(boardRect, 24f * dp, 24f * dp, paint);
        strokePaint.setColor(colCardBorder); strokePaint.setStrokeWidth(1.6f * dp); c.drawRoundRect(boardRect, 24f * dp, 24f * dp, strokePaint);

        float pad = 12f * dp, inL = boardRect.left + pad, inT = boardRect.top + pad;
        float cell = (boardRect.width() - pad * 2f) / gridSize;
        float gap = Math.max(4f * dp, 8f * dp - gridSize * 0.5f * dp), rad = Math.max(8f * dp, 18f * dp - gridSize * 1.2f * dp);

        for (int r = 0; r < gridSize; r++) for (int col = 0; col < gridSize; col++) {
            float cx = inL + col * cell, cy = inT + r * cell;
            tmpRect.set(cx + gap * 0.5f, cy + gap * 0.5f, cx + cell - gap * 0.5f, cy + cell - gap * 0.5f);
            paint.setColor(colCell); c.drawRoundRect(tmpRect, rad, rad, paint);

            if (r == lastR && col == lastC && winR1 < 0) {
                strokePaint.setColor(grid[r][col] == 1 ? 0x66FF5C77 : 0x6638BDF8); strokePaint.setStrokeWidth(1.6f * dp);
                c.drawRoundRect(tmpRect, rad, rad, strokePaint);
            } else if (themeMode != 1) {
                strokePaint.setColor(colCardBorder); strokePaint.setStrokeWidth(1.1f * dp);
                c.drawRoundRect(tmpRect, rad, rad, strokePaint);
            }

            int mark = grid[r][col];
            if (mark != 0) {
                float a = cellAnim[r][col] > 0f ? cellAnim[r][col] : 1f, scale = 1f - (1f - a) * (1f - a);
                float mCx = tmpRect.centerX(), mCy = tmpRect.centerY(), mr = tmpRect.width() * 0.28f * scale;
                strokePaint.setStrokeWidth(Math.max(3f * dp, tmpRect.width() * 0.11f));
                if (mark == 1) {
                    strokePaint.setColor(COL_MARK_X);
                    c.drawLine(mCx - mr, mCy - mr, mCx + mr, mCy + mr, strokePaint);
                    c.drawLine(mCx + mr, mCy - mr, mCx - mr, mCy + mr, strokePaint);
                } else {
                    strokePaint.setColor(COL_MARK_O); c.drawCircle(mCx, mCy, mr, strokePaint);
                }
            }
        }

        // Animated winning strike-through line (only drawn once crossing starts, extends cleanly across outer marks)
        if (winR1 >= 0 && winLineAnim > 0f) {
            float x1 = inL + (winC1 + 0.5f) * cell, y1 = inT + (winR1 + 0.5f) * cell;
            float x2 = inL + (winC2 + 0.5f) * cell, y2 = inT + (winR2 + 0.5f) * cell;
            float dx = x2 - x1, dy = y2 - y1, len = (float) Math.hypot(dx, dy);
            float ext = len > 1f ? (cell * 0.22f / len) : 0f;
            float sx = x1 - dx * ext, sy = y1 - dy * ext, ex = x2 + dx * ext, ey = y2 + dy * ext;
            float t = 1f - (1f - winLineAnim) * (1f - winLineAnim);
            float lw = Math.max(4.5f * dp, cell * 0.12f);
            strokePaint.setColor(0x55FACC15); strokePaint.setStrokeWidth(lw * 1.85f);
            c.drawLine(sx, sy, sx + (ex - sx) * t, sy + (ey - sy) * t, strokePaint);
            strokePaint.setColor(COL_WIN_GOLD); strokePaint.setStrokeWidth(lw);
            c.drawLine(sx, sy, sx + (ex - sx) * t, sy + (ey - sy) * t, strokePaint);
        }

        drawStepperPill(c, gridMinusRect, gridPlusRect, "Grid " + gridSize + "×" + gridSize);
        drawStepperPill(c, winMinusRect, winPlusRect, "Win " + winLen);
    }

    private void drawStepperPill(Canvas c, RectF minus, RectF plus, String value) {
        tmpRect.set(minus.left, minus.top, plus.right, plus.bottom); float pillRad = tmpRect.height() * 0.5f;
        paint.setColor(colDarkPill); c.drawRoundRect(tmpRect, pillRad, pillRad, paint);
        strokePaint.setColor(colCardBorder); strokePaint.setStrokeWidth(1.0f * dp); c.drawRoundRect(tmpRect, pillRad, pillRad, strokePaint);

        float btnPad = 2.5f * dp; paint.setColor(colPillTile);
        tmpRect.set(minus.left + btnPad, minus.top + btnPad, minus.right - btnPad, minus.bottom - btnPad);
        c.drawRoundRect(tmpRect, tmpRect.height() * 0.5f, tmpRect.height() * 0.5f, paint);
        tmpRect.set(plus.left + btnPad, plus.top + btnPad, plus.right - btnPad, plus.bottom - btnPad);
        c.drawRoundRect(tmpRect, tmpRect.height() * 0.5f, tmpRect.height() * 0.5f, paint);

        strokePaint.setColor(COL_NAVY_ICON); strokePaint.setStrokeWidth(2.1f * dp);
        float rSym = Math.min(5f * dp, minus.width() * 0.18f);
        c.drawLine(minus.centerX() - rSym, minus.centerY(), minus.centerX() + rSym, minus.centerY(), strokePaint);
        c.drawLine(plus.centerX() - rSym, plus.centerY(), plus.centerX() + rSym, plus.centerY(), strokePaint);
        c.drawLine(plus.centerX(), plus.centerY() - rSym, plus.centerX(), plus.centerY() + rSym, strokePaint);

        float midW = Math.max(12f * dp, plus.left - minus.right - 6f * dp), sz = 12f * dp;
        textPaint.setTextSize(sz); float w = textPaint.measureText(value);
        if (w > midW) { sz = Math.max(9.5f * dp, sz * (midW / w)); textPaint.setTextSize(sz); }
        textPaint.setTextAlign(Paint.Align.CENTER); textPaint.setColor(colDarkPillText);
        c.drawText(value, (minus.right + plus.left) * 0.5f, minus.centerY() + sz * 0.35f, textPaint);
    }

    public static void drawMiniPreview(Canvas c, RectF r, float dp, int cellBg, int borderCol, int gridLineCol) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), s = new Paint(Paint.ANTI_ALIAS_FLAG);
        s.setStyle(Paint.Style.STROKE); s.setStrokeCap(Paint.Cap.ROUND); s.setStrokeJoin(Paint.Join.ROUND);
        p.setColor(cellBg); c.drawRoundRect(r, 16f * dp, 16f * dp, p);
        s.setColor(borderCol); s.setStrokeWidth(1.2f * dp); c.drawRoundRect(r, 16f * dp, 16f * dp, s);

        float cell = r.width() / 3f, d = cell * 0.24f; s.setColor(gridLineCol); s.setStrokeWidth(2f * dp);
        c.drawLine(r.left + cell, r.top + 8f * dp, r.left + cell, r.bottom - 8f * dp, s);
        c.drawLine(r.left + cell * 2f, r.top + 8f * dp, r.left + cell * 2f, r.bottom - 8f * dp, s);
        c.drawLine(r.left + 8f * dp, r.top + cell, r.right - 8f * dp, r.top + cell, s);
        c.drawLine(r.left + 8f * dp, r.top + cell * 2f, r.right - 8f * dp, r.top + cell * 2f, s);

        s.setStrokeWidth(3.2f * dp); s.setColor(COL_MARK_X);
        float ox = r.left + cell * 0.5f, oy = r.top + cell * 0.5f;
        c.drawLine(ox - d, oy - d, ox + d, oy + d, s); c.drawLine(ox + d, oy - d, ox - d, oy + d, s);
        c.drawLine(r.centerX() - d, r.centerY() - d, r.centerX() + d, r.centerY() + d, s);
        c.drawLine(r.centerX() + d, r.centerY() - d, r.centerX() - d, r.centerY() + d, s);

        s.setColor(COL_MARK_O);
        c.drawCircle(r.left + cell * 2.5f, r.top + cell * 0.5f, cell * 0.25f, s);
        c.drawCircle(r.left + cell * 0.5f, r.top + cell * 2.5f, cell * 0.25f, s);
    }
}