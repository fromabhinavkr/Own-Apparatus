package com.abhinav.ownapp;

import android.annotation.SuppressLint;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Random;

@SuppressWarnings("all")
@SuppressLint({"ViewConstructor", "SetTextI18n"})
public class ThriveLobby extends RelativeLayout {

    public static class SlotMember {
        public boolean occupied = false;
        public String name = "Player";
        public boolean female = false;
        public boolean ready = false;
    }

    public interface LobbyCallback {
        void onRoleChanged(boolean asHost);
        void onInviteFriendToSlot(int slotId, String friendCode);
        void onJoinHostCode(String hostCode);
        void onKickSlot(int slotId);
        void onLocalNameChanged(String newName);
        void onLocalGenderToggled(boolean newFemale);
        void onLocalReadyToggled(boolean newReady);
        void onMatchSettingsChanged(int minutes, int difficulty, int playgroundTheme);
        void onHostStartMatch();
        void onLeaveLobby();
    }

    private final float dp;
    private final int themeState;
    private final LobbyCallback callback;

    private final SlotMember[] squad = {
            new SlotMember(), new SlotMember(), new SlotMember(), new SlotMember()
    };

    private boolean isHost = true;
    private int mySlotId = 0;
    private int matchMinutes = 2, matchDiff = 1, matchPgTheme = 0;
    private String myInviteCode = "Generating code...";
    private String statusMessage = "Share your code & tap [+] to invite 1–3 friends";

    private LobbyStageView stageView;
    private TextView tvSquadBadge, tvStatusPill, tvRoleHost, tvRoleJoin, tvMatchCardTitle, tvMatchCardSub;
    private TextView btnGender, btnEditName, btnMainAction, btnJoinHost;
    private LinearLayout roleSwitchWrap;
    private RelativeLayout modalBackdrop;

    private final int cardBg, cardStroke, panelBg, panelStroke, textMain, textSub, accentCol, accentText, dangerBg, dangerText;

    public ThriveLobby(Context context, int themeState, LobbyCallback callback) {
        super(context);
        this.themeState = themeState;
        this.callback = callback;
        this.dp = context.getResources().getDisplayMetrics().density;

        if (themeState == 0) {
            cardBg = Color.parseColor("#F2F7F0");
            cardStroke = Color.parseColor("#B8D4B2");
            panelBg = Color.parseColor("#E2ECE0");
            panelStroke = Color.parseColor("#C2D8BC");
            textMain = Color.parseColor("#1B3022");
            textSub = Color.parseColor("#4A6B53");
            accentCol = Color.parseColor("#2E7D32");
            accentText = Color.WHITE;
            dangerBg = Color.parseColor("#FDE8E8");
            dangerText = Color.parseColor("#B91C1C");
        } else if (themeState == 1) {
            cardBg = Color.parseColor("#0F2340");
            cardStroke = Color.parseColor("#275085");
            panelBg = Color.parseColor("#163056");
            panelStroke = Color.parseColor("#2B558E");
            textMain = Color.parseColor("#F0F9FF");
            textSub = Color.parseColor("#93C5FD");
            accentCol = Color.parseColor("#0284C7");
            accentText = Color.WHITE;
            dangerBg = Color.parseColor("#2B1626");
            dangerText = Color.parseColor("#FDA4AF");
        } else {
            cardBg = Color.parseColor("#090C14");
            cardStroke = Color.parseColor("#24324A");
            panelBg = Color.parseColor("#121724");
            panelStroke = Color.parseColor("#243047");
            textMain = Color.parseColor("#F8FAFC");
            textSub = Color.parseColor("#94A3B8");
            accentCol = Color.parseColor("#38BDF8");
            accentText = Color.parseColor("#041322");
            dangerBg = Color.parseColor("#241018");
            dangerText = Color.parseColor("#FB7185");
        }

        setClickable(true);
        setFocusable(true);
        buildLobbyUI();
    }

    public void setLobbyState(boolean asHost, int mySlotId, int minutes, int diff, int pgTheme,
                              SlotMember[] members) {
        this.isHost = asHost;
        this.mySlotId = Math.max(0, Math.min(3, mySlotId));
        this.matchMinutes = minutes;
        this.matchDiff = diff;
        this.matchPgTheme = pgTheme;
        if (members != null) {
            for (int i = 0; i < 4 && i < members.length; i++) {
                squad[i].occupied = members[i].occupied;
                squad[i].name = members[i].name;
                squad[i].female = members[i].female;
                squad[i].ready = members[i].ready;
            }
        }
        refreshUI();
    }

    public void setInviteCode(String code) {
        this.myInviteCode = (code != null && !code.isEmpty()) ? code : "Generating code...";
        if (stageView != null) stageView.invalidate();
    }

    public void setStatusMessage(String status) {
        this.statusMessage = (status != null) ? status : "";
        if (tvStatusPill != null) tvStatusPill.setText(this.statusMessage);
    }

    private void buildLobbyUI() {
        stageView = new LobbyStageView(getContext());
        addView(stageView, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        int mH = (int) (18 * dp), mV = (int) (14 * dp);

        // TOP BAR
        LinearLayout topBar = new LinearLayout(getContext());
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        LayoutParams tbLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tbLp.addRule(ALIGN_PARENT_TOP);
        tbLp.setMargins(mH, mV, mH, 0);
        topBar.setLayoutParams(tbLp);

        tvSquadBadge = makeChip("SQUAD  1 / 4", panelBg, panelStroke, textMain, 12.5f);
        LinearLayout.LayoutParams sqLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, (int) (36 * dp));
        sqLp.rightMargin = (int) (8 * dp);
        tvSquadBadge.setLayoutParams(sqLp);
        topBar.addView(tvSquadBadge);

        roleSwitchWrap = new LinearLayout(getContext());
        roleSwitchWrap.setOrientation(LinearLayout.HORIZONTAL);
        roleSwitchWrap.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable rBg = new GradientDrawable();
        rBg.setColor(panelBg);
        rBg.setCornerRadius(100f * dp);
        rBg.setStroke((int) (1.2f * dp), panelStroke);
        roleSwitchWrap.setBackground(rBg);
        int sp = (int) (3 * dp);
        roleSwitchWrap.setPadding(sp, sp, sp, sp);
        LinearLayout.LayoutParams rwLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, (int) (36 * dp));
        rwLp.rightMargin = (int) (10 * dp);
        roleSwitchWrap.setLayoutParams(rwLp);

        tvRoleHost = makeChip("HOST", accentCol, Color.TRANSPARENT, accentText, 12f);
        tvRoleJoin = makeChip("JOIN", Color.TRANSPARENT, Color.TRANSPARENT, textSub, 12f);
        tvRoleHost.setPadding((int) (14 * dp), 0, (int) (14 * dp), 0);
        tvRoleJoin.setPadding((int) (14 * dp), 0, (int) (14 * dp), 0);
        tvRoleHost.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        tvRoleJoin.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        tvRoleHost.setOnClickListener(v -> { if (callback != null && !isHost) callback.onRoleChanged(true); });
        tvRoleJoin.setOnClickListener(v -> { if (callback != null && isHost) callback.onRoleChanged(false); });
        roleSwitchWrap.addView(tvRoleHost);
        roleSwitchWrap.addView(tvRoleJoin);
        topBar.addView(roleSwitchWrap);

        tvStatusPill = new TextView(getContext());
        tvStatusPill.setText(statusMessage);
        tvStatusPill.setTextSize(12f);
        tvStatusPill.setTypeface(Typeface.DEFAULT_BOLD);
        tvStatusPill.setTextColor(Color.WHITE);
        tvStatusPill.setShadowLayer(4f * dp, 0f, 1.5f * dp, Color.argb(200, 0, 0, 0));
        tvStatusPill.setSingleLine(true);
        tvStatusPill.setGravity(Gravity.CENTER_VERTICAL);
        tvStatusPill.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        topBar.addView(tvStatusPill);

        TextView btnCopyCode = makeChip("Copy My Code", panelBg, accentCol, textMain, 12f);
        LinearLayout.LayoutParams cpLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, (int) (36 * dp));
        cpLp.rightMargin = (int) (8 * dp);
        btnCopyCode.setLayoutParams(cpLp);
        btnCopyCode.setOnClickListener(v -> copyMyCode());
        topBar.addView(btnCopyCode);

        TextView btnLeave = makeChip("Leave", dangerBg, dangerText, dangerText, 12.5f);
        btnLeave.setLayoutParams(new LinearLayout.LayoutParams((int) (82 * dp), (int) (36 * dp)));
        btnLeave.setOnClickListener(v -> { if (callback != null) callback.onLeaveLobby(); });
        topBar.addView(btnLeave);
        addView(topBar);

        // BOTTOM BAR
        LinearLayout bottomBar = new LinearLayout(getContext());
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setGravity(Gravity.BOTTOM);
        LayoutParams bbLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bbLp.addRule(ALIGN_PARENT_BOTTOM);
        bbLp.setMargins(mH, 0, mH, mV);
        bottomBar.setLayoutParams(bbLp);

        LinearLayout matchCard = new LinearLayout(getContext());
        matchCard.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable mcBg = new GradientDrawable();
        mcBg.setColor(Color.argb(232, Color.red(cardBg), Color.green(cardBg), Color.blue(cardBg)));
        mcBg.setCornerRadius(18f * dp);
        mcBg.setStroke((int) (1.5f * dp), cardStroke);
        matchCard.setBackground(mcBg);
        matchCard.setPadding((int) (16 * dp), (int) (10 * dp), (int) (16 * dp), (int) (10 * dp));
        LinearLayout.LayoutParams mcLp = new LinearLayout.LayoutParams((int) (220 * dp), ViewGroup.LayoutParams.WRAP_CONTENT);
        mcLp.rightMargin = (int) (10 * dp);
        matchCard.setLayoutParams(mcLp);

        tvMatchCardTitle = new TextView(getContext());
        tvMatchCardTitle.setText("SQUAD BATTLE");
        tvMatchCardTitle.setTextSize(15f);
        tvMatchCardTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvMatchCardTitle.setTextColor(textMain);
        matchCard.addView(tvMatchCardTitle);

        tvMatchCardSub = new TextView(getContext());
        tvMatchCardSub.setText("2 min  •  Medium  •  Light");
        tvMatchCardSub.setTextSize(11.5f);
        tvMatchCardSub.setTypeface(Typeface.DEFAULT_BOLD);
        tvMatchCardSub.setTextColor(textSub);
        matchCard.addView(tvMatchCardSub);
        matchCard.setOnClickListener(v -> {
            if (isHost) showMatchSettingsModal();
            else Toast.makeText(getContext(), "Only the Host can change match rules", Toast.LENGTH_SHORT).show();
        });
        bottomBar.addView(matchCard);

        LinearLayout customRow = new LinearLayout(getContext());
        customRow.setOrientation(LinearLayout.HORIZONTAL);
        customRow.setGravity(Gravity.CENTER);
        customRow.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        btnEditName = makeChip("Edit Name", panelBg, panelStroke, textMain, 12.5f);
        LinearLayout.LayoutParams enLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, (int) (42 * dp));
        enLp.rightMargin = (int) (8 * dp);
        btnEditName.setLayoutParams(enLp);
        btnEditName.setOnClickListener(v -> showEditNameModal());
        customRow.addView(btnEditName);

        btnGender = makeChip("Character: Male", panelBg, panelStroke, textMain, 12.5f);
        LinearLayout.LayoutParams gnLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, (int) (42 * dp));
        gnLp.rightMargin = (int) (8 * dp);
        btnGender.setLayoutParams(gnLp);
        btnGender.setOnClickListener(v -> {
            boolean nextFem = !squad[mySlotId].female;
            squad[mySlotId].female = nextFem;
            refreshUI();
            if (callback != null) callback.onLocalGenderToggled(nextFem);
        });
        customRow.addView(btnGender);

        btnJoinHost = makeChip("Join Host", accentCol, Color.TRANSPARENT, accentText, 12.5f);
        btnJoinHost.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, (int) (42 * dp)));
        btnJoinHost.setVisibility(GONE);
        btnJoinHost.setOnClickListener(v -> showConnectModal(0, false));
        customRow.addView(btnJoinHost);
        bottomBar.addView(customRow);

        btnMainAction = new TextView(getContext());
        btnMainAction.setText("PLAY");
        btnMainAction.setTextSize(17f);
        btnMainAction.setLetterSpacing(0.06f);
        btnMainAction.setTypeface(Typeface.DEFAULT_BOLD);
        btnMainAction.setGravity(Gravity.CENTER);
        btnMainAction.setLayoutParams(new LinearLayout.LayoutParams((int) (168 * dp), (int) (50 * dp)));
        btnMainAction.setOnClickListener(v -> {
            if (isHost) {
                if (getFriendCount() < 1) {
                    Toast.makeText(getContext(), "Invite at least 1 friend to start!", Toast.LENGTH_SHORT).show();
                    showConnectModal(findFirstEmptyFriendSlot(), true);
                } else if (callback != null) {
                    callback.onHostStartMatch();
                }
            } else {
                if (!squad[0].occupied) {
                    showConnectModal(0, false);
                } else {
                    boolean nextReady = !squad[mySlotId].ready;
                    squad[mySlotId].ready = nextReady;
                    refreshUI();
                    if (callback != null) callback.onLocalReadyToggled(nextReady);
                }
            }
        });
        bottomBar.addView(btnMainAction);
        addView(bottomBar);

        modalBackdrop = new RelativeLayout(getContext());
        modalBackdrop.setBackgroundColor(Color.parseColor("#C8000000"));
        modalBackdrop.setClickable(true);
        modalBackdrop.setFocusable(true);
        modalBackdrop.setVisibility(GONE);
        modalBackdrop.setElevation(20f * dp);
        modalBackdrop.setOnClickListener(v -> closeModal());
        addView(modalBackdrop, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private int getFriendCount() {
        int c = 0;
        for (int i = 1; i <= 3; i++) if (squad[i].occupied) c++;
        return c;
    }

    private int findFirstEmptyFriendSlot() {
        for (int i = 1; i <= 3; i++) if (!squad[i].occupied) return i;
        return 1;
    }

    private void refreshUI() {
        int totalPlayers = 0;
        for (SlotMember m : squad) if (m.occupied) totalPlayers++;
        tvSquadBadge.setText("SQUAD  " + totalPlayers + " / 4");

        boolean canSwitchRole = (isHost && getFriendCount() == 0) || (!isHost && !squad[0].occupied);
        roleSwitchWrap.setVisibility(canSwitchRole ? VISIBLE : GONE);
        styleChip(tvRoleHost, isHost ? accentCol : Color.TRANSPARENT, Color.TRANSPARENT, isHost ? accentText : textSub);
        styleChip(tvRoleJoin, !isHost ? accentCol : Color.TRANSPARENT, Color.TRANSPARENT, !isHost ? accentText : textSub);

        String[] diffNames = {"Easy", "Medium", "Difficult"};
        String[] pgNames = {"Light", "Dark", "Space"};
        tvMatchCardTitle.setText(isHost ? "SQUAD BATTLE  ✎" : "SQUAD BATTLE");
        tvMatchCardSub.setText(matchMinutes + " min  •  " + diffNames[Math.max(0, Math.min(2, matchDiff))]
                + "  •  " + pgNames[Math.max(0, Math.min(2, matchPgTheme))]);

        btnGender.setText("Character: " + (squad[mySlotId].female ? "Female" : "Male"));
        btnJoinHost.setVisibility((!isHost && !squad[0].occupied) ? VISIBLE : GONE);

        GradientDrawable actBg = new GradientDrawable();
        actBg.setCornerRadius(16f * dp);
        if (isHost) {
            boolean canPlay = getFriendCount() >= 1;
            btnMainAction.setText(canPlay ? "PLAY" : "ADD FRIEND");
            actBg.setColor(canPlay ? Color.parseColor("#FACC15") : accentCol);
            btnMainAction.setTextColor(canPlay ? Color.parseColor("#0F172A") : accentText);
        } else {
            if (!squad[0].occupied) {
                btnMainAction.setText("JOIN HOST");
                actBg.setColor(accentCol);
                btnMainAction.setTextColor(accentText);
            } else {
                boolean rdy = squad[mySlotId].ready;
                btnMainAction.setText(rdy ? "READY ✓" : "READY UP");
                actBg.setColor(rdy ? Color.parseColor("#22C55E") : Color.parseColor("#FACC15"));
                btnMainAction.setTextColor(Color.parseColor("#0F172A"));
            }
        }
        btnMainAction.setBackground(actBg);
        if (stageView != null) stageView.invalidate();
    }

    private void copyMyCode() {
        ClipboardManager cm = (ClipboardManager) getContext().getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("ThriveInviteCode", myInviteCode));
            Toast.makeText(getContext(), "Invite code copied — share with your friend!", Toast.LENGTH_SHORT).show();
        }
    }

    // =========================================================================
    // IN-LOBBY MODALS
    // =========================================================================
    private void showConnectModal(final int slotId, final boolean hostInviting) {
        LinearLayout card = openModalCard(hostInviting ? ("INVITE FRIEND (SLOT " + slotId + ")") : "JOIN HOST'S SQUAD", 460);

        card.addView(makeLabel("1. SHARE YOUR INVITE CODE"));
        LinearLayout myRow = new LinearLayout(getContext());
        myRow.setOrientation(LinearLayout.HORIZONTAL);
        myRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView tvCode = new TextView(getContext());
        tvCode.setText(myInviteCode);
        tvCode.setTextSize(13f);
        tvCode.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        tvCode.setTextColor(textMain);
        tvCode.setSingleLine(true);
        tvCode.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable cBg = new GradientDrawable();
        cBg.setColor(panelBg); cBg.setCornerRadius(12f * dp); cBg.setStroke((int) (1.2f * dp), panelStroke);
        tvCode.setBackground(cBg);
        tvCode.setPadding((int) (12 * dp), 0, (int) (12 * dp), 0);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, (int) (42 * dp), 1f);
        cLp.rightMargin = (int) (8 * dp);
        tvCode.setLayoutParams(cLp);
        myRow.addView(tvCode);

        TextView bCopy = makeChip("Copy", accentCol, Color.TRANSPARENT, accentText, 13f);
        bCopy.setLayoutParams(new LinearLayout.LayoutParams((int) (88 * dp), (int) (42 * dp)));
        bCopy.setOnClickListener(v -> copyMyCode());
        myRow.addView(bCopy);
        card.addView(myRow);

        TextView l2 = makeLabel(hostInviting ? "2. PASTE FRIEND'S INVITE CODE" : "2. PASTE HOST'S INVITE CODE");
        LinearLayout.LayoutParams l2Lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        l2Lp.topMargin = (int) (12 * dp); l2Lp.bottomMargin = (int) (5 * dp);
        l2.setLayoutParams(l2Lp);
        card.addView(l2);

        LinearLayout inRow = new LinearLayout(getContext());
        inRow.setOrientation(LinearLayout.HORIZONTAL);
        inRow.setGravity(Gravity.CENTER_VERTICAL);
        EditText etCode = new EditText(getContext());
        etCode.setHint("Paste TH-... code here");
        etCode.setHintTextColor(textSub);
        etCode.setTextColor(textMain);
        etCode.setTextSize(13f);
        etCode.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        etCode.setSingleLine(true);
        GradientDrawable iBg = new GradientDrawable();
        iBg.setColor(panelBg); iBg.setCornerRadius(12f * dp); iBg.setStroke((int) (1.2f * dp), panelStroke);
        etCode.setBackground(iBg);
        etCode.setPadding((int) (12 * dp), 0, (int) (12 * dp), 0);
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(0, (int) (42 * dp), 1f);
        iLp.rightMargin = (int) (8 * dp);
        etCode.setLayoutParams(iLp);
        inRow.addView(etCode);

        TextView bPaste = makeChip("Paste", panelBg, panelStroke, textMain, 13f);
        bPaste.setLayoutParams(new LinearLayout.LayoutParams((int) (88 * dp), (int) (42 * dp)));
        bPaste.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getContext().getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null && cm.getPrimaryClip().getItemCount() > 0) {
                CharSequence txt = cm.getPrimaryClip().getItemAt(0).coerceToText(getContext());
                if (txt != null) etCode.setText(txt.toString().trim());
            }
        });
        inRow.addView(bPaste);
        card.addView(inRow);

        LinearLayout foot = new LinearLayout(getContext());
        foot.setOrientation(LinearLayout.HORIZONTAL);
        foot.setGravity(Gravity.END);
        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fLp.topMargin = (int) (14 * dp);
        foot.setLayoutParams(fLp);

        TextView bCancel = makeChip("Cancel", panelBg, panelStroke, textMain, 13f);
        LinearLayout.LayoutParams cnLp = new LinearLayout.LayoutParams((int) (96 * dp), (int) (42 * dp));
        cnLp.rightMargin = (int) (8 * dp);
        bCancel.setLayoutParams(cnLp);
        bCancel.setOnClickListener(v -> closeModal());
        foot.addView(bCancel);

        TextView bGo = makeChip(hostInviting ? "Connect Friend" : "Join Lobby", accentCol, Color.TRANSPARENT, accentText, 13.5f);
        bGo.setLayoutParams(new LinearLayout.LayoutParams((int) (148 * dp), (int) (42 * dp)));
        bGo.setOnClickListener(v -> {
            String code = etCode.getText().toString().trim();
            closeModal();
            if (callback != null) {
                if (hostInviting) callback.onInviteFriendToSlot(slotId, code);
                else callback.onJoinHostCode(code);
            }
        });
        foot.addView(bGo);
        card.addView(foot);
    }

    private void showEditNameModal() {
        LinearLayout card = openModalCard("CUSTOMIZE PLAYER NAME", 360);
        EditText et = new EditText(getContext());
        et.setText(squad[mySlotId].name);
        et.setHint("Enter display name");
        et.setHintTextColor(textSub);
        et.setTextColor(textMain);
        et.setTextSize(15f);
        et.setTypeface(Typeface.DEFAULT_BOLD);
        et.setSingleLine(true);
        et.setFilters(new InputFilter[]{new InputFilter.LengthFilter(14)});
        GradientDrawable iBg = new GradientDrawable();
        iBg.setColor(panelBg); iBg.setCornerRadius(12f * dp); iBg.setStroke((int) (1.2f * dp), accentCol);
        et.setBackground(iBg);
        et.setPadding((int) (14 * dp), (int) (10 * dp), (int) (14 * dp), (int) (10 * dp));
        card.addView(et);

        LinearLayout foot = new LinearLayout(getContext());
        foot.setOrientation(LinearLayout.HORIZONTAL);
        foot.setGravity(Gravity.END);
        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fLp.topMargin = (int) (14 * dp);
        foot.setLayoutParams(fLp);

        TextView bCancel = makeChip("Cancel", panelBg, panelStroke, textMain, 13f);
        LinearLayout.LayoutParams cnLp = new LinearLayout.LayoutParams((int) (90 * dp), (int) (40 * dp));
        cnLp.rightMargin = (int) (8 * dp);
        bCancel.setLayoutParams(cnLp);
        bCancel.setOnClickListener(v -> closeModal());
        foot.addView(bCancel);

        TextView bSave = makeChip("Save Name", accentCol, Color.TRANSPARENT, accentText, 13.5f);
        bSave.setLayoutParams(new LinearLayout.LayoutParams((int) (120 * dp), (int) (40 * dp)));
        bSave.setOnClickListener(v -> {
            String clean = sanitizeName(et.getText().toString(), isHost ? "Host" : "Player");
            squad[mySlotId].name = clean;
            closeModal();
            refreshUI();
            if (callback != null) callback.onLocalNameChanged(clean);
        });
        foot.addView(bSave);
        card.addView(foot);
    }

    private void showMatchSettingsModal() {
        LinearLayout card = openModalCard("MATCH RULES", 430);
        final int[] selMin = {matchMinutes}, selDiff = {matchDiff}, selPg = {matchPgTheme};

        card.addView(makeLabel("MATCH DURATION (MINUTES)"));
        LinearLayout tRow = new LinearLayout(getContext());
        tRow.setOrientation(LinearLayout.HORIZONTAL);
        tRow.setGravity(Gravity.CENTER_VERTICAL);
        EditText etMin = new EditText(getContext());
        etMin.setText(String.valueOf(selMin[0]));
        etMin.setInputType(InputType.TYPE_CLASS_NUMBER);
        etMin.setTextSize(14f);
        etMin.setTypeface(Typeface.DEFAULT_BOLD);
        etMin.setTextColor(textMain);
        etMin.setGravity(Gravity.CENTER);
        GradientDrawable mBg = new GradientDrawable();
        mBg.setColor(panelBg); mBg.setCornerRadius(10f * dp); mBg.setStroke((int) (1.2f * dp), panelStroke);
        etMin.setBackground(mBg);
        LinearLayout.LayoutParams emLp = new LinearLayout.LayoutParams((int) (54 * dp), (int) (38 * dp));
        emLp.rightMargin = (int) (8 * dp);
        etMin.setLayoutParams(emLp);
        tRow.addView(etMin);

        int[] presets = {1, 2, 3, 5};
        final TextView[] chips = new TextView[presets.length];
        for (int i = 0; i < presets.length; i++) {
            final int mins = presets[i];
            chips[i] = makeChip(mins + "m", selMin[0] == mins ? accentCol : panelBg, panelStroke, selMin[0] == mins ? accentText : textMain, 13f);
            LinearLayout.LayoutParams chLp = new LinearLayout.LayoutParams((int) (58 * dp), (int) (38 * dp));
            chLp.rightMargin = (int) (6 * dp);
            chips[i].setLayoutParams(chLp);
            chips[i].setOnClickListener(v -> {
                selMin[0] = mins;
                etMin.setText(String.valueOf(mins));
                for (int k = 0; k < presets.length; k++) {
                    styleChip(chips[k], presets[k] == mins ? accentCol : panelBg, panelStroke, presets[k] == mins ? accentText : textMain);
                }
            });
            tRow.addView(chips[i]);
        }
        card.addView(tRow);

        LinearLayout optRow = new LinearLayout(getContext());
        optRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams oLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        oLp.topMargin = (int) (12 * dp);
        optRow.setLayoutParams(oLp);

        final String[] dNames = {"Easy", "Medium", "Difficult"};
        TextView bDiff = makeChip("Mode: " + dNames[selDiff[0]], panelBg, accentCol, textMain, 13f);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(0, (int) (40 * dp), 1f);
        dLp.rightMargin = (int) (8 * dp);
        bDiff.setLayoutParams(dLp);
        bDiff.setOnClickListener(v -> {
            selDiff[0] = (selDiff[0] + 1) % 3;
            bDiff.setText("Mode: " + dNames[selDiff[0]]);
        });
        optRow.addView(bDiff);

        final String[] pNames = {"Light", "Dark", "Space"};
        TextView bPg = makeChip("Map: " + pNames[selPg[0]], panelBg, accentCol, textMain, 13f);
        bPg.setLayoutParams(new LinearLayout.LayoutParams(0, (int) (40 * dp), 1f));
        bPg.setOnClickListener(v -> {
            selPg[0] = (selPg[0] + 1) % 3;
            bPg.setText("Map: " + pNames[selPg[0]]);
        });
        optRow.addView(bPg);
        card.addView(optRow);

        LinearLayout foot = new LinearLayout(getContext());
        foot.setOrientation(LinearLayout.HORIZONTAL);
        foot.setGravity(Gravity.END);
        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fLp.topMargin = (int) (14 * dp);
        foot.setLayoutParams(fLp);

        TextView bDone = makeChip("Apply Rules", accentCol, Color.TRANSPARENT, accentText, 13.5f);
        bDone.setLayoutParams(new LinearLayout.LayoutParams((int) (136 * dp), (int) (42 * dp)));
        bDone.setOnClickListener(v -> {
            try {
                int parsed = Integer.parseInt(etMin.getText().toString().trim());
                if (parsed >= 1 && parsed <= 30) selMin[0] = parsed;
            } catch (Exception ignored) {}
            matchMinutes = selMin[0];
            matchDiff = selDiff[0];
            matchPgTheme = selPg[0];
            closeModal();
            refreshUI();
            if (callback != null) callback.onMatchSettingsChanged(matchMinutes, matchDiff, matchPgTheme);
        });
        foot.addView(bDone);
        card.addView(foot);
    }

    private LinearLayout openModalCard(String title, int widthDp) {
        modalBackdrop.removeAllViews();
        modalBackdrop.setVisibility(VISIBLE);
        LinearLayout card = new LinearLayout(getContext());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setClickable(true);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(cardBg); bg.setCornerRadius(24f * dp); bg.setStroke((int) (1.6f * dp), cardStroke);
        card.setBackground(bg);
        int pad = (int) (18 * dp);
        card.setPadding(pad, (int) (16 * dp), pad, (int) (16 * dp));
        LayoutParams lp = new LayoutParams((int) (widthDp * dp), ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.addRule(CENTER_IN_PARENT);
        card.setLayoutParams(lp);

        TextView tv = new TextView(getContext());
        tv.setText(title);
        tv.setTextSize(16.5f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setTextColor(textMain);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tLp.bottomMargin = (int) (10 * dp);
        tv.setLayoutParams(tLp);
        card.addView(tv);

        modalBackdrop.addView(card);
        return card;
    }

    private void closeModal() {
        modalBackdrop.removeAllViews();
        modalBackdrop.setVisibility(GONE);
    }

    private TextView makeLabel(String text) {
        TextView tv = new TextView(getContext());
        tv.setText(text);
        tv.setTextSize(11f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setTextColor(textSub);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = (int) (5 * dp);
        tv.setLayoutParams(lp);
        return tv;
    }

    private TextView makeChip(String text, int bg, int stroke, int txtCol, float spSize) {
        TextView tv = new TextView(getContext());
        tv.setText(text);
        tv.setTextSize(spSize);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding((int) (14 * dp), 0, (int) (14 * dp), 0);
        styleChip(tv, bg, stroke, txtCol);
        return tv;
    }

    private void styleChip(TextView tv, int bg, int stroke, int txtCol) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(bg);
        gd.setCornerRadius(100f * dp);
        if (stroke != Color.TRANSPARENT) gd.setStroke((int) (1.2f * dp), stroke);
        tv.setBackground(gd);
        tv.setTextColor(txtCol);
    }

    public static String sanitizeName(String raw, String fallback) {
        if (raw == null) return fallback;
        String clean = raw.replaceAll("[|;,#\\r\\n]", "").trim();
        if (clean.length() > 14) clean = clean.substring(0, 14).trim();
        return clean.isEmpty() ? fallback : clean;
    }

    // =========================================================================
    // PROCEDURAL PIXEL-SHADED LOBBY STAGE (ALPINE DAY / MOONLIT NIGHT / SPACE)
    // =========================================================================
    private class LobbyStageView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF rect = new RectF();
        private final RectF[] slotTouchRects = {new RectF(), new RectF(), new RectF(), new RectF()};
        private final ThriveCharacterRenderer charRenderer = new ThriveCharacterRenderer(dp);
        private final ThriveCharacterRenderer.HairPhysicsChain[] hairChains = {
                new ThriveCharacterRenderer.HairPhysicsChain(), new ThriveCharacterRenderer.HairPhysicsChain(),
                new ThriveCharacterRenderer.HairPhysicsChain(), new ThriveCharacterRenderer.HairPhysicsChain()
        };

        private Bitmap cachedBackdrop = null;
        private int cachedW = -1, cachedH = -1, cachedPgTheme = -1;
        private Bitmap[] cloudSprites = null;
        private int cachedCloudTheme = -1;

        private final float[] cloudX = new float[6], cloudY = new float[6], cloudSpd = new float[6], cloudScale = new float[6];
        private final int[] cloudType = new int[6], cloudAlpha = new int[6];
        private final float[] starX = new float[85], starY = new float[85], starR = new float[85], starPh = new float[85];
        private final int[] starCol = new int[85];
        private boolean animLayersSeeded = false;
        private float animPhase = 0f;

        LobbyStageView(Context context) {
            super(context);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeCap(Paint.Cap.ROUND);
            strokePaint.setStrokeJoin(Paint.Join.ROUND);
            textPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            textPaint.setTextAlign(Paint.Align.CENTER);
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            releaseCachedBitmaps();
        }

        private void releaseCachedBitmaps() {
            if (cachedBackdrop != null) {
                if (!cachedBackdrop.isRecycled()) cachedBackdrop.recycle();
                cachedBackdrop = null;
            }
            if (cloudSprites != null) {
                for (Bitmap b : cloudSprites) if (b != null && !b.isRecycled()) b.recycle();
                cloudSprites = null;
            }
            cachedW = -1; cachedH = -1; cachedPgTheme = -1; cachedCloudTheme = -1;
        }

        private void ensureAnimatedLayersSeeded() {
            if (animLayersSeeded) return;
            animLayersSeeded = true;
            Random rng = new Random(90421L);
            for (int i = 0; i < cloudX.length; i++) {
                cloudX[i] = (i / (float) cloudX.length) + rng.nextFloat() * 0.14f;
                cloudY[i] = 0.04f + (i % 3) * 0.075f + rng.nextFloat() * 0.03f;
                cloudScale[i] = (i < 3) ? (0.72f + rng.nextFloat() * 0.25f) : (1.02f + rng.nextFloat() * 0.36f);
                cloudSpd[i] = (0.00014f + rng.nextFloat() * 0.00018f) * (i < 3 ? 0.65f : 1.15f);
                cloudType[i] = i % 3;
                cloudAlpha[i] = (i < 3) ? (165 + rng.nextInt(35)) : (210 + rng.nextInt(35));
            }
            int[] sCols = {
                    Color.WHITE, Color.parseColor("#DBEAFE"), Color.parseColor("#FEF3C7"),
                    Color.parseColor("#E0E7FF"), Color.parseColor("#FDE68A"), Color.parseColor("#BAE6FD")
            };
            for (int i = 0; i < starX.length; i++) {
                starX[i] = rng.nextFloat();
                starY[i] = rng.nextFloat() * 0.54f;
                starR[i] = (0.75f + rng.nextFloat() * 1.45f) * dp;
                starPh[i] = rng.nextFloat() * 6.283f;
                starCol[i] = sCols[rng.nextInt(sCols.length)];
            }
        }

        private void ensureBackdropCache(int wi, int hi, int pgTheme) {
            if (cachedBackdrop != null && !cachedBackdrop.isRecycled()
                    && cachedW == wi && cachedH == hi && cachedPgTheme == pgTheme) {
                return;
            }
            if (cachedBackdrop != null && !cachedBackdrop.isRecycled()) cachedBackdrop.recycle();
            cachedW = wi; cachedH = hi; cachedPgTheme = pgTheme;
            cachedBackdrop = Bitmap.createBitmap(wi, hi, Bitmap.Config.ARGB_8888);
            Canvas bc = new Canvas(cachedBackdrop);

            // Step 1: Pixel-shaded base terrain + sky + perspective floor rendered into fast offscreen buffer
            int pw = Math.min(540, Math.max(320, wi / 2));
            int ph = Math.max(180, Math.round(pw * (hi / (float) wi)));
            Bitmap pixelBase = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888);
            if (pgTheme == 0) {
                renderPixelAlpineBackdrop(pixelBase, false);
            } else if (pgTheme == 1) {
                renderPixelAlpineBackdrop(pixelBase, true);
            } else {
                renderPixelSpaceBackdrop(pixelBase);
            }
            bc.drawBitmap(pixelBase, null, new RectF(0, 0, wi, hi), bmpPaint);
            pixelBase.recycle();

            // Step 2: Crisp native-resolution foreground foliage, stones, stars, celestial bodies, or deck lines
            if (pgTheme == 0) {
                overlayCrispAlpineDetails(bc, wi, hi, false);
            } else if (pgTheme == 1) {
                overlayCrispAlpineDetails(bc, wi, hi, true);
            } else {
                overlayCrispSpaceDetails(bc, wi, hi);
            }

            // Step 3: Volumetric pixel-synthesized cumulus cloud sprites (Day & Night only — NEVER Space)
            if (pgTheme != 2 && (cloudSprites == null || cachedCloudTheme != pgTheme)) {
                if (cloudSprites != null) {
                    for (Bitmap b : cloudSprites) if (b != null && !b.isRecycled()) b.recycle();
                }
                cloudSprites = new Bitmap[3];
                for (int i = 0; i < 3; i++) {
                    cloudSprites[i] = bakeSeamlessFbmCloud(pgTheme == 1, 1301 + i * 211);
                }
                cachedCloudTheme = pgTheme;
            }
        }

        // =====================================================================
        // PIXEL-SHADED ALPINE DAY / MOONLIT NIGHT TERRAIN & PERSPECTIVE GROUND
        // =====================================================================
        private void renderPixelAlpineBackdrop(Bitmap target, boolean isNight) {
            int pw = target.getWidth(), ph = target.getHeight();
            int[] px = new int[pw * ph];

            float horizonY = ph * 0.54f;
            float lightX = pw * 0.76f, lightY = ph * 0.20f;

            // Precompute 3 layered ridged-multifractal mountain skylines + slopes
            float[] m1 = new float[pw], m2 = new float[pw], m3 = new float[pw];
            float[] s1 = new float[pw], s2 = new float[pw], s3 = new float[pw];
            for (int x = 0; x < pw; x++) {
                float u = x / (float) pw;
                float valley = 0.22f * (float) Math.exp(-Math.pow((u - 0.50f) / 0.24f, 2.0));
                float r1 = ridgedFbm1D(u * 3.8f + 1.4f, 5, 101);
                float r2 = ridgedFbm1D(u * 4.6f + 7.2f, 5, 207);
                float r3 = ridgedFbm1D(u * 3.2f + 13.5f, 4, 319);
                m1[x] = horizonY - (0.06f + Math.max(0f, r1 - valley * 0.75f) * 0.31f) * ph;
                m2[x] = horizonY - (0.03f + Math.max(0f, r2 - valley * 0.55f) * 0.23f) * ph;
                m3[x] = horizonY + 0.015f * ph - (0.02f + Math.max(0f, r3 - valley * 0.35f) * 0.13f) * ph;
            }
            for (int x = 0; x < pw; x++) {
                int xl = Math.max(0, x - 1), xr = Math.min(pw - 1, x + 1);
                s1[x] = (m1[xr] - m1[xl]) * 0.5f;
                s2[x] = (m2[xr] - m2[xl]) * 0.5f;
                s3[x] = (m3[xr] - m3[xl]) * 0.5f;
            }

            // Palette definitions for Day vs. Moonlit Night
            int skyZenith   = isNight ? 0xFF020612 : 0xFF134894;
            int skyUpper    = isNight ? 0xFF07162E : 0xFF2B74C4;
            int skyMid      = isNight ? 0xFF102A50 : 0xFF69AEE4;
            int skyHorizon  = isNight ? 0xFF21466E : 0xFFDAEBF5;
            int hazeColor   = isNight ? 0xFF1C3F68 : 0xFFCDE1F2;

            for (int y = 0; y < ph; y++) {
                float fy = y / (float) ph;
                int rowOff = y * pw;

                // Sky base color for this scanline
                int rowSky;
                if (y <= horizonY + 4) {
                    float t = clamp01(y / Math.max(1f, horizonY));
                    if (t < 0.33f) rowSky = lerpColor(skyZenith, skyUpper, t / 0.33f);
                    else if (t < 0.70f) rowSky = lerpColor(skyUpper, skyMid, (t - 0.33f) / 0.37f);
                    else rowSky = lerpColor(skyMid, skyHorizon, (t - 0.70f) / 0.30f);
                } else {
                    rowSky = skyHorizon;
                }

                for (int x = 0; x < pw; x++) {
                    if (y < horizonY) {
                        // Determine which mountain layer (if any) covers (x, y)
                        if (y >= m3[x]) {
                            // Near forested foothill ridge
                            float depth = clamp01((y - m3[x]) / Math.max(1f, horizonY - m3[x]));
                            float micro = fbm2D(x * 0.045f, y * 0.045f, 3, 411);
                            float slopeLit = clamp01(0.5f + s3[x] * 0.55f + (micro - 0.5f) * 0.45f);
                            int darkCol = isNight ? 0xFF051120 : 0xFF1D3B23;
                            int litCol  = isNight ? 0xFF143150 : 0xFF477240;
                            int col = lerpColor(darkCol, litCol, slopeLit);
                            // Subtle low ground mist near base
                            col = lerpColor(col, isNight ? 0xFF122C4A : 0xFFAEC7B8, depth * 0.20f);
                            px[rowOff + x] = col;
                        } else if (y >= m2[x]) {
                            // Mid-ground rugged granite & snow alpine range
                            float alt = clamp01((horizonY - y) / (ph * 0.25f));
                            float rockTex = fbm2D(x * 0.032f, y * 0.048f, 4, 521);
                            float strata = valueNoise(x * 0.015f, y * 0.14f + rockTex * 2.4f, 523);
                            float lit = clamp01(0.46f + s2[x] * 0.42f + (rockTex - 0.5f) * 0.55f);

                            int rockDark = isNight ? 0xFF08162B : 0xFF2B3E4C;
                            int rockLit  = isNight ? 0xFF254770 : 0xFF7B8E99;
                            int col = lerpColor(rockDark, rockLit, clamp01(lit * 0.8f + strata * 0.2f));

                            // Realistic snow lodged in upper ridges & gentler hollows
                            float snowMask = alt + (rockTex - 0.48f) * 0.42f - Math.abs(s2[x]) * 0.07f;
                            if (snowMask > 0.48f) {
                                float sf = clamp01((snowMask - 0.48f) / 0.14f);
                                int snowCol = lerpColor(isNight ? 0xFF486B94 : 0xFFAEC4DA,
                                        isNight ? 0xFFCEE3F8 : 0xFFFFFDF8, lit);
                                col = lerpColor(col, snowCol, sf);
                            }
                            float valleyMist = clamp01(1f - alt * 1.45f) * 0.42f;
                            px[rowOff + x] = lerpColor(col, hazeColor, valleyMist);
                        } else if (y >= m1[x]) {
                            // Far towering snow-covered peaks with strong aerial perspective
                            float alt = clamp01((horizonY - y) / (ph * 0.34f));
                            float rockTex = fbm2D(x * 0.026f, y * 0.040f, 3, 613);
                            float lit = clamp01(0.48f + s1[x] * 0.38f + (rockTex - 0.5f) * 0.45f);

                            int rockDark = isNight ? 0xFF102544 : 0xFF53759B;
                            int rockLit  = isNight ? 0xFF2E5482 : 0xFF9AB7D4;
                            int col = lerpColor(rockDark, rockLit, lit);

                            float snowMask = alt + (rockTex - 0.46f) * 0.38f;
                            if (snowMask > 0.42f) {
                                float sf = clamp01((snowMask - 0.42f) / 0.15f);
                                int snowCol = lerpColor(isNight ? 0xFF5C82AC : 0xFFC5D8EC,
                                        isNight ? 0xFFD8EBFC : 0xFFF8FBFF, lit);
                                col = lerpColor(col, snowCol, sf);
                            }
                            float aerial = 0.28f + clamp01(1f - alt * 1.2f) * 0.45f;
                            px[rowOff + x] = lerpColor(col, hazeColor, aerial);
                        } else {
                            // Pure atmospheric sky + solar/lunar scattering glow + subtle cirrus wisps
                            float dx = x - lightX, dy = y - lightY;
                            float dist = (float) Math.hypot(dx, dy);
                            float glow = (float) Math.exp(-dist / (ph * (isNight ? 0.32f : 0.42f)));
                            int col = lerpColor(rowSky, isNight ? 0xFF4D89C8 : 0xFFFFF4CC, glow * (isNight ? 0.46f : 0.62f));

                            // Faint high-altitude cirrus streaks in upper sky
                            if (fy < 0.36f) {
                                float cirrus = fbm2D(x * 0.008f + y * 0.012f, y * 0.055f, 3, 709);
                                if (cirrus > 0.60f) {
                                    float cf = clamp01((cirrus - 0.60f) / 0.25f) * (1f - fy / 0.36f) * (isNight ? 0.22f : 0.36f);
                                    col = lerpColor(col, isNight ? 0xFF93C5FD : 0xFFFFFFFF, cf);
                                }
                            }
                            px[rowOff + x] = col;
                        }
                    } else {
                        // =====================================================
                        // PERSPECTIVE-PROJECTED REALISTIC GROUND & MEADOW FLOOR
                        // =====================================================
                        float dy = (y - horizonY + 1.5f) / (ph - horizonY); // 0 at horizon -> 1 at bottom
                        float wz = 1.0f / (dy + 0.085f);                    // World depth (recedes toward horizon)
                        float wx = ((x - pw * 0.5f) / (pw * 0.5f)) * wz * 1.15f;

                        // Multi-scale organic ground noise (large meadow patches + fine turf/soil grain)
                        float macro = fbm2D(wx * 0.45f + 3.1f, wz * 0.45f + 1.7f, 3, 811);
                        float detail = fbm2D(wx * 2.4f + 9.2f, wz * 2.4f + 5.4f, 3, 823);
                        float grain = valueNoise(wx * 11.5f, wz * 11.5f, 829);

                        // Natural trodden dirt/moss clearing in the center where the 4 squad pedestals stand
                        float padDist = (float) Math.hypot((x - pw * 0.54f) / (pw * 0.40f), (y - ph * 0.68f) / (ph * 0.16f));
                        float dirtBlend = clamp01(1.0f - (padDist - 0.55f + (macro - 0.5f) * 0.45f) * 1.8f);

                        int grassDark, grassMid, grassBright, soilDark, soilLit;
                        if (isNight) {
                            grassDark   = 0xFF061322;
                            grassMid    = 0xFF0E263D;
                            grassBright = 0xFF1B405E;
                            soilDark    = 0xFF0C1826;
                            soilLit     = 0xFF1C3046;
                        } else {
                            grassDark   = 0xFF244320;
                            grassMid    = 0xFF426F32;
                            grassBright = 0xFF6B9847;
                            soilDark    = 0xFF4D4536;
                            soilLit     = 0xFF7B6F57;
                        }

                        float turfTone = clamp01(macro * 0.55f + detail * 0.30f + grain * 0.15f);
                        int turfCol = (turfTone < 0.5f)
                                ? lerpColor(grassDark, grassMid, turfTone * 2f)
                                : lerpColor(grassMid, grassBright, (turfTone - 0.5f) * 2f);

                        int soilCol = lerpColor(soilDark, soilLit, clamp01(detail * 0.65f + grain * 0.35f));
                        int col = lerpColor(turfCol, soilCol, dirtBlend * 0.62f);

                        // Dappled warm sunlight / cool moonlight pools across the meadow
                        float sunPool = (float) Math.exp(-Math.pow((x - pw * 0.58f) / (pw * 0.48f), 2.0)) * (0.4f + 0.6f * macro);
                        col = lerpColor(col, isNight ? 0xFF3A72A8 : 0xFFD9E69B, sunPool * (isNight ? 0.22f : 0.24f));

                        // Distance haze blending smoothly into the horizon line + subtle foreground vignette
                        float distFog = clamp01((0.18f - dy) / 0.18f);
                        col = lerpColor(col, isNight ? 0xFF153152 : 0xFF9EB9AC, distFog * 0.52f);

                        float vignette = clamp01((dy - 0.68f) / 0.32f) * 0.42f;
                        col = lerpColor(col, isNight ? 0xFF02060E : 0xFF0D1D0D, vignette);

                        px[rowOff + x] = col;
                    }
                }
            }
            target.setPixels(px, 0, pw, 0, 0, pw, ph);
        }

        private void overlayCrispAlpineDetails(Canvas c, float w, float h, boolean isNight) {
            float horizonY = h * 0.54f;
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

            // 1. Crisp Sun or Photorealistic Cratered Moon
            if (!isNight) {
                float sunX = w * 0.76f, sunY = h * 0.20f, sunR = Math.min(w, h) * 0.082f;
                // Subtle diagonal sunbeam shafts
                Path rayPath = new Path();
                float[] rayAngles = {134f, 150f, 165f, 182f, 204f};
                for (float deg : rayAngles) {
                    double a1 = Math.toRadians(deg - 2.8), a2 = Math.toRadians(deg + 2.8);
                    float len = Math.max(w, h) * 0.68f;
                    rayPath.reset();
                    rayPath.moveTo(sunX, sunY);
                    rayPath.lineTo(sunX + (float) Math.cos(a1) * len, sunY + (float) Math.sin(a1) * len);
                    rayPath.lineTo(sunX + (float) Math.cos(a2) * len, sunY + (float) Math.sin(a2) * len);
                    rayPath.close();
                    p.setShader(new RadialGradient(sunX, sunY, len,
                            new int[]{Color.argb(22, 255, 250, 224), Color.TRANSPARENT},
                            new float[]{0f, 1f}, Shader.TileMode.CLAMP));
                    c.drawPath(rayPath, p);
                }
                p.setShader(new RadialGradient(sunX, sunY, sunR * 2.2f,
                        new int[]{Color.WHITE, Color.parseColor("#FFFCE3"), Color.argb(90, 255, 232, 165), Color.TRANSPARENT},
                        new float[]{0f, 0.34f, 0.62f, 1f}, Shader.TileMode.CLAMP));
                c.drawCircle(sunX, sunY, sunR * 2.2f, p);
                p.setShader(null);
            } else {
                drawBakedStarfield(c, w, horizonY * 0.92f, 160, 505L, false);
                drawPixelShadedMoon(c, w * 0.76f, h * 0.20f, Math.min(w, h) * 0.085f);
            }

            // 2. Layered Pine / Conifer Silhouette Treeline along the foothills (adds rich natural scale)
            drawConiferTreeline(c, w, horizonY + 2f * dp, 412L,
                    isNight ? Color.parseColor("#040D1B") : Color.parseColor("#18351E"),
                    isNight ? Color.parseColor("#0D2440") : Color.parseColor("#2B5330"), 1.0f);

            // 3. Depth-sorted realistic curved grass clusters, wildflowers & weathered 3D stones across ground
            Random rng = new Random(isNight ? 902L : 901L);
            Paint bladeP = new Paint(Paint.ANTI_ALIAS_FLAG);
            bladeP.setStyle(Paint.Style.STROKE);
            bladeP.setStrokeCap(Paint.Cap.ROUND);
            Path bladePath = new Path();

            // Draw back-to-front in 18 depth bands for realistic overlap & perspective scaling
            for (int band = 0; band < 18; band++) {
                float depth = (band + 0.5f) / 18f;
                float bandY = horizonY + 4f * dp + depth * (h - horizonY - 6f * dp);
                int tuftsInBand = 16 + (int) (depth * 14);

                // Occasional weathered mossy stones in mid/foreground bands
                if (band >= 3 && band <= 15 && band % 3 == 0) {
                    for (int st = 0; st < 2; st++) {
                        float sx = (st == 0 ? (0.04f + rng.nextFloat() * 0.20f) : (0.76f + rng.nextFloat() * 0.20f)) * w;
                        float sy = bandY + (rng.nextFloat() - 0.5f) * 10f * dp;
                        float sr = (6f + depth * 12f) * dp;
                        drawWeatheredRock(c, sx, sy, sr, isNight, rng);
                    }
                }

                for (int t = 0; t < tuftsInBand; t++) {
                    float gx = rng.nextFloat() * w;
                    float gy = bandY + (rng.nextFloat() - 0.5f) * 14f * dp;
                    // Keep the very center of pedestal pads lighter so characters stand cleanly
                    float clearDist = (float) Math.hypot((gx - w * 0.52f) / (w * 0.34f), (gy - h * 0.67f) / (h * 0.10f));
                    if (clearDist < 0.85f && rng.nextFloat() < 0.65f) continue;

                    float scale = 0.40f + depth * 1.15f;
                    int blades = 3 + rng.nextInt(4);
                    // Tiny ambient occlusion dark shadow at grass clump base
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(Color.argb((int) (45 + depth * 45), 4, 12, 6));
                    c.drawOval(gx - 5f * dp * scale, gy - 1.5f * dp * scale, gx + 5f * dp * scale, gy + 2.2f * dp * scale, p);

                    for (int b = 0; b < blades; b++) {
                        float bLen = (6.5f + rng.nextFloat() * 8.5f) * dp * scale;
                        float spread = ((b / (float) Math.max(1, blades - 1)) - 0.5f) * 10f * dp * scale + (rng.nextFloat() - 0.5f) * 3f * dp;
                        float bend = spread * 1.45f;
                        bladePath.reset();
                        bladePath.moveTo(gx + spread * 0.25f, gy);
                        bladePath.quadTo(gx + spread * 0.55f, gy - bLen * 0.58f, gx + bend, gy - bLen);

                        bladeP.setStrokeWidth((0.85f + depth * 1.05f) * dp);
                        if (isNight) {
                            int bCol = (b % 3 == 0) ? Color.parseColor("#2A5E84")
                                    : (b % 2 == 0 ? Color.parseColor("#163956") : Color.parseColor("#0B2036"));
                            bladeP.setColor(bCol);
                            bladeP.setAlpha(155 + (int) (depth * 75));
                        } else {
                            int bCol = (b % 3 == 0) ? Color.parseColor("#8AB85C")
                                    : (b % 2 == 0 ? Color.parseColor("#54853B") : Color.parseColor("#2C5324"));
                            bladeP.setColor(bCol);
                            bladeP.setAlpha(175 + (int) (depth * 65));
                        }
                        c.drawPath(bladePath, bladeP);
                    }

                    // Occasional tiny alpine wildflowers in sunlit Day mode
                    if (!isNight && depth > 0.22f && rng.nextFloat() < 0.085f) {
                        int[] fCols = {Color.parseColor("#FEF9C3"), Color.WHITE, Color.parseColor("#FDE047"), Color.parseColor("#E0F2FE")};
                        p.setColor(fCols[rng.nextInt(fCols.length)]);
                        c.drawCircle(gx + (rng.nextFloat() - 0.5f) * 5f * dp, gy - (7f + rng.nextFloat() * 5f) * dp * scale, (1.2f + depth * 1.1f) * dp, p);
                    }
                }
            }
        }

        private void drawWeatheredRock(Canvas c, float cx, float cy, float r, boolean isNight, Random rng) {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setStyle(Paint.Style.FILL);
            // Ground contact ambient occlusion
            p.setColor(Color.argb(110, 0, 0, 0));
            c.drawOval(cx - r * 1.15f, cy - r * 0.15f, cx + r * 1.25f, cy + r * 0.52f, p);

            Path rock = new Path();
            rock.moveTo(cx - r, cy + r * 0.25f);
            rock.lineTo(cx - r * 0.85f, cy - r * 0.35f);
            rock.lineTo(cx - r * 0.22f, cy - r * 0.65f);
            rock.lineTo(cx + r * 0.48f, cy - r * 0.52f);
            rock.lineTo(cx + r * 0.96f, cy - r * 0.05f);
            rock.lineTo(cx + r * 0.88f, cy + r * 0.32f);
            rock.close();

            p.setShader(new LinearGradient(cx + r * 0.6f, cy - r * 0.65f, cx - r * 0.6f, cy + r * 0.4f,
                    isNight ? Color.parseColor("#3B5978") : Color.parseColor("#9DA89E"),
                    isNight ? Color.parseColor("#0F1D2E") : Color.parseColor("#3E4942"),
                    Shader.TileMode.CLAMP));
            c.drawPath(rock, p);
            p.setShader(null);

            // Moss / rim highlight on top facet
            p.setColor(isNight ? Color.argb(75, 147, 197, 253) : Color.argb(85, 124, 168, 92));
            c.drawOval(cx - r * 0.45f, cy - r * 0.55f, cx + r * 0.55f, cy - r * 0.18f, p);
        }

        private void drawConiferTreeline(Canvas c, float w, float baseY, long seed, int darkCol, int litCol, float scale) {
            Random rng = new Random(seed);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setStyle(Paint.Style.FILL);
            Path tree = new Path();
            float x = -8f * dp;
            while (x < w + 10f * dp) {
                float treeH = (11f + rng.nextFloat() * 18f) * dp * scale;
                float treeW = treeH * (0.26f + rng.nextFloat() * 0.13f);
                float ty = baseY + (rng.nextFloat() - 0.45f) * 5f * dp;
                p.setColor(rng.nextBoolean() ? darkCol : litCol);

                tree.reset();
                tree.moveTo(x, ty - treeH);
                tree.lineTo(x + treeW * 0.42f, ty - treeH * 0.60f);
                tree.lineTo(x + treeW * 0.22f, ty - treeH * 0.62f);
                tree.lineTo(x + treeW * 0.75f, ty - treeH * 0.28f);
                tree.lineTo(x + treeW * 0.48f, ty - treeH * 0.30f);
                tree.lineTo(x + treeW, ty + 4f * dp);
                tree.lineTo(x - treeW, ty + 4f * dp);
                tree.lineTo(x - treeW * 0.48f, ty - treeH * 0.30f);
                tree.lineTo(x - treeW * 0.75f, ty - treeH * 0.28f);
                tree.lineTo(x - treeW * 0.22f, ty - treeH * 0.62f);
                tree.lineTo(x - treeW * 0.42f, ty - treeH * 0.60f);
                tree.close();
                c.drawPath(tree, p);
                x += (4.0f + rng.nextFloat() * 5.8f) * dp;
            }
        }

        // =====================================================================
        // PIXEL-SHADED DEEP SPACE COSMOS + BRUSHED TITANIUM ORBITAL DECK
        // =====================================================================
        private void renderPixelSpaceBackdrop(Bitmap target) {
            int pw = target.getWidth(), ph = target.getHeight();
            int[] px = new int[pw * ph];
            float deckY = ph * 0.57f;

            for (int y = 0; y < ph; y++) {
                int rowOff = y * pw;
                if (y < deckY) {
                    float fy = y / deckY;
                    for (int x = 0; x < pw; x++) {
                        float fx = x / (float) pw;
                        // Multi-octave gaseous cosmic nebulae with dark dust lanes
                        float n1 = fbm2D(fx * 3.2f + 1.2f, fy * 2.4f + 0.8f, 4, 911);
                        float n2 = fbm2D(fx * 5.4f + n1 * 1.4f, fy * 4.2f - n1 * 1.1f, 3, 929);
                        float dust = fbm2D(fx * 6.5f + 4.0f, fy * 5.5f + 2.0f, 3, 941);

                        float band = (float) Math.exp(-Math.pow((fy - (0.38f + (fx - 0.5f) * 0.32f)) / 0.34f, 2.0));
                        float nebBlue = clamp01((n1 - 0.36f) * 1.9f) * band;
                        float nebViolet = clamp01((n2 - 0.42f) * 2.1f) * band;
                        float dustCut = 1f - clamp01((dust - 0.54f) * 2.4f) * 0.65f;

                        int r = (int) clamp((3f + nebViolet * 64f + nebBlue * 14f) * dustCut, 0f, 255f);
                        int g = (int) clamp((5f + nebBlue * 46f + nebViolet * 22f) * dustCut, 0f, 255f);
                        int b = (int) clamp((12f + nebBlue * 96f + nebViolet * 82f) * dustCut, 0f, 255f);
                        px[rowOff + x] = Color.rgb(r, g, b);
                    }
                } else {
                    // Perspective-projected brushed titanium / obsidian orbital deck floor
                    float dy = (y - deckY + 1.0f) / (ph - deckY);
                    float wz = 1.0f / (dy + 0.10f);
                    for (int x = 0; x < pw; x++) {
                        float wx = ((x - pw * 0.5f) / (pw * 0.5f)) * wz * 1.35f;
                        float metalGrain = valueNoise(wx * 16f, wz * 4f, 953);
                        float panelVar = valueNoise((float) Math.floor(wx * 1.6f), (float) Math.floor(wz * 1.2f), 967);

                        // Subtle reflected nebula & planet sheen across the polished floor
                        float refl = (float) Math.exp(-Math.pow((x - pw * 0.72f) / (pw * 0.34f), 2.0)) * (1f - dy * 0.55f);
                        int base = lerpColor(0xFF0A101D, 0xFF152238, clamp01(panelVar * 0.55f + metalGrain * 0.25f));
                        base = lerpColor(base, 0xFF285582, refl * 0.36f);
                        // Distance darkening + foreground depth
                        base = lerpColor(base, 0xFF03050B, clamp01((dy - 0.55f) / 0.45f) * 0.55f);
                        px[rowOff + x] = base;
                    }
                }
            }
            target.setPixels(px, 0, pw, 0, 0, pw, ph);
        }

        private void overlayCrispSpaceDetails(Canvas c, float w, float h) {
            float deckY = h * 0.57f;
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

            // 1. Crisp multi-magnitude stars & distant spiral galaxy
            drawBakedStarfield(c, w, deckY + 4f * dp, 250, 888L, true);
            drawSpiralGalaxy(c, w * 0.22f, h * 0.23f, Math.min(w, h) * 0.13f);

            // 2. Ray-shaded 3D Ringed Gas Giant + orbiting pixel-shaded cratered moon
            float planetR = Math.min(w, h) * 0.21f;
            drawRayShadedRingedPlanet(c, w * 0.77f, h * 0.35f, planetR);
            drawPixelShadedMoon(c, w * 0.54f, h * 0.20f, Math.min(w, h) * 0.044f);

            // 3. Curved blue atmospheric planet horizon rim peeking behind the orbital deck
            float curveR = w * 1.55f;
            float curveCY = deckY + curveR - h * 0.06f;
            p.setStyle(Paint.Style.FILL);
            p.setShader(new RadialGradient(w * 0.5f, curveCY, curveR + 18f * dp,
                    new int[]{Color.parseColor("#040B18"), Color.parseColor("#0B2A52"), Color.argb(185, 56, 189, 248), Color.TRANSPARENT},
                    new float[]{0.945f, 0.985f, 0.994f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(w * 0.5f, curveCY, curveR + 18f * dp, p);
            p.setShader(null);

            // Clip deck overlay strictly below deckY
            c.save();
            c.clipRect(0, deckY, w, h);
            Paint lineP = new Paint(Paint.ANTI_ALIAS_FLAG);
            lineP.setStyle(Paint.Style.STROKE);
            float vanishX = w * 0.5f, vanishY = h * 0.28f;
            for (int i = -7; i <= 7; i++) {
                float bx = w * 0.5f + i * (w * 0.13f);
                float t = (deckY - vanishY) / (h - vanishY);
                float tx = vanishX + (bx - vanishX) * t;
                lineP.setStrokeWidth(1.6f * dp);
                lineP.setColor(Color.argb(115, 2, 5, 12));
                c.drawLine(tx, deckY, bx, h, lineP);
                lineP.setStrokeWidth(0.9f * dp);
                lineP.setColor(Color.argb(46, 56, 189, 248));
                c.drawLine(tx + 1f * dp, deckY, bx + 1f * dp, h, lineP);
            }
            for (int r = 1; r <= 5; r++) {
                float frac = (r * r) / 25f;
                float ry = deckY + (h - deckY) * frac;
                lineP.setStrokeWidth(1.3f * dp);
                lineP.setColor(Color.argb(95, 2, 5, 12));
                c.drawLine(0, ry, w, ry, lineP);
                lineP.setStrokeWidth(0.8f * dp);
                lineP.setColor(Color.argb(30 + r * 9, 56, 189, 248));
                c.drawLine(0, ry + 1f * dp, w, ry + 1f * dp, lineP);
            }
            c.restore();

            // Crisp luminous cyan viewing-ledge railing glow along horizon deck edge
            p.setShader(new LinearGradient(0, deckY - 3f * dp, 0, deckY + 6f * dp,
                    new int[]{Color.TRANSPARENT, Color.argb(190, 56, 189, 248), Color.TRANSPARENT},
                    new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
            c.drawRect(0, deckY - 3f * dp, w, deckY + 6f * dp, p);
            p.setShader(null);
        }

        // =====================================================================
        // SEAMLESS PIXEL-SYNTHESIZED VOLUMETRIC CLOUDS (ZERO TOP/EDGE CUTOFF!)
        // =====================================================================
        private Bitmap bakeSeamlessFbmCloud(boolean isNight, long seed) {
            final int bw = 200, bh = 104;
            int[] px = new int[bw * bh];
            int s = (int) seed;

            // Sun/Moon sits upper-right, so cloud crowns face upper-right and bellies shade lower-left
            int litCol   = isNight ? 0xFFD4E6FA : 0xFFFFFDF7;
            int midCol   = isNight ? 0xFF3E5E88 : 0xFFE3EEF9;
            int shadeCol = isNight ? 0xFF0E1D36 : 0xFF93ADC7;

            // 4 overlapping cumulus lobes centered safely inside the bitmap (never near edges)
            float[][] lobes = {
                    {0.34f, 0.58f, 0.22f, 0.21f},
                    {0.48f, 0.45f, 0.24f, 0.26f},
                    {0.63f, 0.54f, 0.21f, 0.22f},
                    {0.50f, 0.62f, 0.32f, 0.16f}
            };

            for (int y = 0; y < bh; y++) {
                float v = y / (float) (bh - 1);
                // Hard mathematical guarantee: zero alpha within 10% of top/bottom border
                float vyFade = smoothstep(0.06f, 0.22f, Math.min(v, 1f - v));
                if (vyFade <= 0.001f) continue;

                int rowOff = y * bw;
                for (int x = 0; x < bw; x++) {
                    float u = x / (float) (bw - 1);
                    float vxFade = smoothstep(0.05f, 0.20f, Math.min(u, 1f - u));
                    float borderMask = vxFade * vyFade;
                    if (borderMask <= 0.001f) continue;

                    float d = sampleCloudDensity(u, v, lobes, s) * borderMask;
                    if (d <= 0.01f) continue;

                    // Directional light-marching step toward upper-right sun/moon for volumetric shading
                    float dTowardLight = sampleCloudDensity(u + 0.045f, v - 0.065f, lobes, s);
                    float lightExposure = clamp01(0.58f + (d - dTowardLight) * 1.45f + (0.58f - v) * 0.72f);

                    int col = (lightExposure < 0.50f)
                            ? lerpColor(shadeCol, midCol, lightExposure * 2f)
                            : lerpColor(midCol, litCol, (lightExposure - 0.50f) * 2f);

                    int alpha = (int) clamp(smoothstep(0.04f, 0.52f, d) * (isNight ? 205f : 242f), 0f, 255f);
                    px[rowOff + x] = (alpha << 24) | (col & 0x00FFFFFF);
                }
            }

            Bitmap bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
            bmp.setPixels(px, 0, bw, 0, 0, bw, bh);
            return bmp;
        }

        private float sampleCloudDensity(float u, float v, float[][] lobes, int seed) {
            float env = 0f;
            for (float[] l : lobes) {
                float dx = (u - l[0]) / l[2];
                float dy = (v - l[1]) / l[3];
                float r2 = dx * dx + dy * dy;
                if (r2 < 1f) {
                    float w = 1f - r2;
                    env = Math.max(env, w * w);
                }
            }
            if (env <= 0.001f) return 0f;
            float n = fbm2D(u * 6.8f + seed * 0.01f, v * 5.2f + seed * 0.02f, 4, seed);
            float billow = clamp01(env * 1.25f + (n - 0.48f) * 0.68f);
            // Flatten cloud underside subtly like real atmospheric condensation level
            if (v > 0.66f) billow *= smoothstep(0.84f, 0.66f, v);
            return billow * smoothstep(0f, 0.18f, env);
        }

        // =====================================================================
        // RAY-SHADED 3D CRATERED MOON & RINGED GAS GIANT (PIXEL-ACCURATE)
        // =====================================================================
        private void drawPixelShadedMoon(Canvas c, float cx, float cy, float r) {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setShader(new RadialGradient(cx, cy, r * 3.6f,
                    new int[]{Color.argb(115, 186, 230, 253), Color.argb(38, 96, 165, 250), Color.TRANSPARENT},
                    new float[]{0.18f, 0.52f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, r * 3.6f, p);
            p.setShader(null);

            int sz = Math.max(44, Math.min(180, (int) (r * 2.1f)));
            Bitmap moonBmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888);
            int[] px = new int[sz * sz];
            float half = sz * 0.5f, rad = half * 0.94f;
            // Light from upper-right-front
            float lx = 0.42f, ly = -0.34f, lz = 0.84f;

            // Pre-generate deterministic crater coords on unit sphere projection
            Random rng = new Random(3301L);
            float[][] craters = new float[14][3];
            for (int i = 0; i < craters.length; i++) {
                float a = rng.nextFloat() * 6.283f, d = (float) Math.sqrt(rng.nextFloat()) * 0.78f;
                craters[i][0] = (float) Math.cos(a) * d;
                craters[i][1] = (float) Math.sin(a) * d;
                craters[i][2] = 0.06f + rng.nextFloat() * 0.10f;
            }

            for (int y = 0; y < sz; y++) {
                float ny = (y - half) / rad;
                int rowOff = y * sz;
                for (int x = 0; x < sz; x++) {
                    float nx = (x - half) / rad;
                    float r2 = nx * nx + ny * ny;
                    if (r2 >= 1f) continue;
                    float nz = (float) Math.sqrt(1f - r2);

                    // Lunar regolith + dark volcanic maria
                    float maria = fbm2D(nx * 2.2f + 4.1f, ny * 2.2f + 2.7f, 4, 3313);
                    float fine = fbm2D(nx * 9.5f, ny * 9.5f, 3, 3319);

                    // Perturb surface normal with crater bowls & raised rims
                    float bnx = nx, bny = ny;
                    float craterShade = 0f;
                    for (float[] cr : craters) {
                        float dx = nx - cr[0], dy = ny - cr[1];
                        float cd = (float) Math.hypot(dx, dy) / cr[2];
                        if (cd < 1.15f && cd > 0.001f) {
                            float slope = (cd < 0.75f) ? (-cd * 0.45f) : ((1.15f - cd) * 0.65f);
                            bnx += (dx / (cd * cr[2])) * slope * 0.032f;
                            bny += (dy / (cd * cr[2])) * slope * 0.032f;
                            if (cd < 0.80f) craterShade -= 0.08f * (1f - cd / 0.80f);
                        }
                    }

                    float ndl = clamp01(bnx * lx + bny * ly + nz * lz);
                    float limb = 0.70f + 0.30f * nz;
                    float albedo = clamp01(0.78f - smoothstep(0.46f, 0.72f, maria) * 0.34f + (fine - 0.5f) * 0.14f + craterShade);
                    float lum = clamp01(albedo * (0.28f + 0.82f * ndl) * limb);

                    int rr = (int) clamp(lum * 238f, 0f, 255f);
                    int gg = (int) clamp(lum * 244f, 0f, 255f);
                    int bb = (int) clamp(lum * 254f, 0f, 255f);
                    int alpha = (int) (smoothstep(1.0f, 0.94f, (float) Math.sqrt(r2)) * 255f);
                    px[rowOff + x] = (alpha << 24) | (rr << 16) | (gg << 8) | bb;
                }
            }
            moonBmp.setPixels(px, 0, sz, 0, 0, sz, sz);
            c.drawBitmap(moonBmp, null, new RectF(cx - r * 1.06f, cy - r * 1.06f, cx + r * 1.06f, cy + r * 1.06f), bmpPaint);
            moonBmp.recycle();
        }

        private void drawRayShadedRingedPlanet(Canvas c, float cx, float cy, float r) {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            // Outer atmospheric glow
            p.setShader(new RadialGradient(cx - r * 0.25f, cy - r * 0.25f, r * 1.48f,
                    new int[]{Color.argb(68, 56, 189, 248), Color.TRANSPARENT},
                    new float[]{0.62f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, r * 1.48f, p);
            p.setShader(null);

            // Back half of icy dust rings
            drawPlanetaryRingHalf(c, cx, cy, r, true);

            // Ray-shaded 3D banded gas giant sphere
            int sz = Math.max(96, Math.min(240, (int) (r * 2.1f)));
            Bitmap pBmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888);
            int[] px = new int[sz * sz];
            float half = sz * 0.5f, rad = half * 0.95f;
            float lx = -0.62f, ly = -0.45f, lz = 0.64f; // Sunlit upper-left, dark terminator lower-right
            float cosT = (float) Math.cos(Math.toRadians(18.0)), sinT = (float) Math.sin(Math.toRadians(18.0));

            for (int y = 0; y < sz; y++) {
                float ny = (y - half) / rad;
                int rowOff = y * sz;
                for (int x = 0; x < sz; x++) {
                    float nx = (x - half) / rad;
                    float r2 = nx * nx + ny * ny;
                    if (r2 >= 1f) continue;
                    float nz = (float) Math.sqrt(1f - r2);

                    // Rotate coordinates into planet's tilted axial frame for turbulent zonal gas bands
                    float rx = nx * cosT - ny * sinT;
                    float ry = nx * sinT + ny * cosT;
                    float turb = fbm2D(rx * 2.6f + 5.0f, ry * 7.5f + 2.0f, 3, 743);
                    float lat = ry + (turb - 0.5f) * 0.14f;
                    float band = 0.5f + 0.5f * (float) Math.sin(lat * 18.0f + turb * 3.2f);
                    float band2 = 0.5f + 0.5f * (float) Math.cos(lat * 9.5f);

                    int baseCol = lerpColor(0xFF4D6A8A, 0xFFD9BE98, band * 0.72f + band2 * 0.28f);
                    baseCol = lerpColor(baseCol, 0xFF93B8D8, clamp01(1f - Math.abs(lat) * 1.4f) * 0.28f);

                    // Realistic Lambertian terminator + Fresnel atmospheric cyan rim scatter
                    float ndl = clamp01(nx * lx + ny * ly + nz * lz);
                    float shade = 0.04f + 0.96f * (float) Math.pow(ndl, 0.85);
                    float rim = (float) Math.pow(1f - nz, 3.2) * clamp01(ndl * 2.4f);

                    int rr = (int) clamp(Color.red(baseCol) * shade + rim * 120f, 0f, 255f);
                    int gg = (int) clamp(Color.green(baseCol) * shade + rim * 205f, 0f, 255f);
                    int bb = (int) clamp(Color.blue(baseCol) * shade + rim * 255f, 0f, 255f);
                    int alpha = (int) (smoothstep(1.0f, 0.96f, (float) Math.sqrt(r2)) * 255f);
                    px[rowOff + x] = (alpha << 24) | (rr << 16) | (gg << 8) | bb;
                }
            }
            pBmp.setPixels(px, 0, sz, 0, 0, sz, sz);
            c.drawBitmap(pBmp, null, new RectF(cx - r * 1.05f, cy - r * 1.05f, cx + r * 1.05f, cy + r * 1.05f), bmpPaint);
            pBmp.recycle();

            // Front half of planetary rings
            drawPlanetaryRingHalf(c, cx, cy, r, false);
        }

        private void drawPlanetaryRingHalf(Canvas c, float cx, float cy, float r, boolean backHalf) {
            c.save();
            c.translate(cx, cy);
            c.rotate(-18f);
            float outerX = r * 2.28f, outerY = r * 0.54f;
            if (backHalf) c.clipRect(-outerX - 10f, -outerY - 10f, outerX + 10f, 0f);
            else c.clipRect(-outerX - 10f, 0f, outerX + 10f, outerY + 10f);

            Paint rp = new Paint(Paint.ANTI_ALIAS_FLAG);
            rp.setStyle(Paint.Style.STROKE);
            float[] ringRadii  = {1.34f, 1.48f, 1.62f, 1.78f, 1.94f, 2.08f};
            float[] ringWidths = {4.2f, 7.6f, 5.2f, 2.6f, 8.8f, 3.8f};
            int[] ringCols = {
                    Color.argb(backHalf ? 55 : 90, 148, 163, 184),
                    Color.argb(backHalf ? 105 : 165, 226, 210, 182),
                    Color.argb(backHalf ? 78 : 125, 186, 206, 224),
                    Color.argb(backHalf ? 30 : 50, 80, 95, 118),
                    Color.argb(backHalf ? 92 : 148, 198, 222, 240),
                    Color.argb(backHalf ? 48 : 88, 148, 163, 184)
            };
            RectF ov = new RectF();
            for (int i = 0; i < ringRadii.length; i++) {
                float rx = r * ringRadii[i], ry = rx * 0.23f;
                rp.setStrokeWidth(ringWidths[i] * dp * (r / (76f * dp)));
                rp.setColor(ringCols[i]);
                ov.set(-rx, -ry, rx, ry);
                c.drawOval(ov, rp);
            }
            c.restore();
        }

        private void drawBakedStarfield(Canvas c, float w, float maxH, int count, long seed, boolean withDiffraction) {
            Random rng = new Random(seed);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setStyle(Paint.Style.FILL);
            int[] cols = {Color.WHITE, Color.parseColor("#BFDBFE"), Color.parseColor("#FEF08A"), Color.parseColor("#FED7AA"), Color.parseColor("#E0E7FF")};
            for (int i = 0; i < count; i++) {
                float sx = rng.nextFloat() * w;
                float sy = rng.nextFloat() * maxH;
                float mag = rng.nextFloat();
                float sr = (mag > 0.96f ? (1.7f + rng.nextFloat() * 1.0f) : (0.45f + mag * 1.05f)) * dp;
                p.setColor(cols[rng.nextInt(cols.length)]);
                p.setAlpha(105 + (int) (mag * 150));
                c.drawCircle(sx, sy, sr, p);
                if (withDiffraction && mag > 0.965f) {
                    p.setAlpha(135);
                    float spk = sr * 4.2f;
                    c.drawRect(sx - spk, sy - 0.5f * dp, sx + spk, sy + 0.5f * dp, p);
                    c.drawRect(sx - 0.5f * dp, sy - spk, sx + 0.5f * dp, sy + spk, p);
                }
            }
        }

        private void drawSpiralGalaxy(Canvas c, float cx, float cy, float r) {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            c.save();
            c.translate(cx, cy);
            c.rotate(-22f);
            c.scale(1.45f, 0.52f);
            p.setShader(new RadialGradient(0, 0, Math.max(1f, r),
                    new int[]{Color.argb(185, 255, 248, 220), Color.argb(90, 147, 197, 253), Color.argb(32, 139, 92, 246), Color.TRANSPARENT},
                    new float[]{0f, 0.24f, 0.62f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(0, 0, r, p);
            p.setShader(null);
            for (int arm = 0; arm < 2; arm++) {
                double baseA = arm * Math.PI;
                for (int k = 1; k <= 24; k++) {
                    float t = k / 24f;
                    double ang = baseA + t * 3.8;
                    float dist = r * (0.14f + t * 0.78f);
                    p.setColor(Color.argb((int) ((1f - t) * 140), 186, 230, 253));
                    c.drawCircle((float) Math.cos(ang) * dist, (float) Math.sin(ang) * dist, (1.1f + (1f - t) * 2.2f) * dp, p);
                }
            }
            c.restore();
        }

        // =====================================================================
        // FAST DETERMINISTIC PROCEDURAL NOISE MATH
        // =====================================================================
        private float hash2D(int x, int y, int seed) {
            int h = x * 374761393 + y * 668265263 + seed * 1442695041;
            h = (h ^ (h >>> 13)) * 1274126177;
            return ((h ^ (h >>> 16)) & 0x7FFFFFFF) / 2147483647f;
        }

        private float valueNoise(float x, float y, int seed) {
            int ix = (int) Math.floor(x), iy = (int) Math.floor(y);
            float fx = x - ix, fy = y - iy;
            float u = fx * fx * (3f - 2f * fx), v = fy * fy * (3f - 2f * fy);
            float n00 = hash2D(ix, iy, seed);
            float n10 = hash2D(ix + 1, iy, seed);
            float n01 = hash2D(ix, iy + 1, seed);
            float n11 = hash2D(ix + 1, iy + 1, seed);
            float nx0 = n00 + (n10 - n00) * u;
            float nx1 = n01 + (n11 - n01) * u;
            return nx0 + (nx1 - nx0) * v;
        }

        private float fbm2D(float x, float y, int octaves, int seed) {
            float sum = 0f, amp = 0.5f, norm = 0f;
            for (int i = 0; i < octaves; i++) {
                sum += valueNoise(x, y, seed + i * 31) * amp;
                norm += amp;
                x *= 2.03f; y *= 2.03f; amp *= 0.5f;
            }
            return sum / norm;
        }

        private float ridgedFbm1D(float x, int octaves, int seed) {
            float sum = 0f, amp = 0.5f, norm = 0f, weight = 1f;
            for (int i = 0; i < octaves; i++) {
                float n = valueNoise(x, i * 1.7f, seed + i * 19);
                float ridge = 1f - Math.abs(n * 2f - 1f);
                ridge = ridge * ridge * weight;
                weight = clamp01(ridge * 1.8f);
                sum += ridge * amp;
                norm += amp;
                x *= 2.12f; amp *= 0.5f;
            }
            return sum / norm;
        }

        private float clamp01(float v) { return v < 0f ? 0f : (v > 1f ? 1f : v); }
        private float clamp(float v, float lo, float hi) { return v < lo ? lo : (v > hi ? hi : v); }
        private float smoothstep(float e0, float e1, float x) {
            float t = clamp01((x - e0) / (e1 - e0));
            return t * t * (3f - 2f * t);
        }

        private int lerpColor(int c1, int c2, float t) {
            t = clamp01(t);
            int r = (int) (Color.red(c1) + (Color.red(c2) - Color.red(c1)) * t);
            int g = (int) (Color.green(c1) + (Color.green(c2) - Color.green(c1)) * t);
            int b = (int) (Color.blue(c1) + (Color.blue(c2) - Color.blue(c1)) * t);
            return 0xFF000000 | (r << 16) | (g << 8) | b;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int wi = getWidth(), hi = getHeight();
            if (wi <= 0 || hi <= 0) return;
            float w = wi, h = hi;
            animPhase += 0.045f;

            ensureAnimatedLayersSeeded();
            ensureBackdropCache(wi, hi, matchPgTheme);

            boolean isLight = (matchPgTheme == 0);
            boolean isNight = (matchPgTheme == 1);
            boolean isSpace = (matchPgTheme == 2);

            // 1. Pre-baked photorealistic procedural backdrop
            paint.setStyle(Paint.Style.FILL);
            paint.setAlpha(255);
            bmpPaint.setAlpha(255);
            if (cachedBackdrop != null && !cachedBackdrop.isRecycled()) {
                canvas.drawBitmap(cachedBackdrop, 0f, 0f, bmpPaint);
            }

            // 2. Live twinkling stars (Dark & Space)
            if (!isLight) {
                int limit = isSpace ? starX.length : 52;
                for (int i = 0; i < limit; i++) {
                    float tw = 0.35f + 0.65f * (0.5f + 0.5f * (float) Math.sin(animPhase * 1.3f + starPh[i]));
                    paint.setColor(starCol[i]);
                    paint.setAlpha((int) (tw * (isSpace ? 215 : 175)));
                    canvas.drawCircle(starX[i] * w, starY[i] * h, starR[i], paint);
                }
                paint.setAlpha(255);
            }

            // 3. Smoothly drifting seamless volumetric cumulus clouds (Light & Dark ONLY — never Space)
            if (!isSpace && cloudSprites != null) {
                for (int i = 0; i < cloudX.length; i++) {
                    cloudX[i] += cloudSpd[i];
                    if (cloudX[i] > 1.24f) cloudX[i] = -0.24f;
                    Bitmap sprite = cloudSprites[cloudType[i]];
                    if (sprite == null || sprite.isRecycled()) continue;
                    float cw = 215f * dp * cloudScale[i];
                    float ch = cw * (sprite.getHeight() / (float) sprite.getWidth());
                    float cx = cloudX[i] * w - cw * 0.5f;
                    float cy = cloudY[i] * h;
                    rect.set(cx, cy, cx + cw, cy + ch);
                    bmpPaint.setAlpha(cloudAlpha[i]);
                    canvas.drawBitmap(sprite, null, rect, bmpPaint);
                }
                bmpPaint.setAlpha(255);
            }

            // 4. Drifting golden/blue fireflies over the moonlit meadow
            if (isNight) {
                for (int i = 0; i < 16; i++) {
                    float fx = (((i * 73) % 100) / 100f) * w + (float) Math.sin(animPhase * 0.8f + i * 1.7f) * 18f * dp;
                    float fy = h * (0.55f + ((i * 29) % 32) / 100f) + (float) Math.cos(animPhase * 0.65f + i) * 9f * dp;
                    float glow = 0.35f + 0.65f * (0.5f + 0.5f * (float) Math.sin(animPhase * 2.1f + i * 2.3f));
                    paint.setColor(i % 2 == 0 ? Color.parseColor("#FEF08A") : Color.parseColor("#BAE6FD"));
                    paint.setAlpha((int) (glow * 68));
                    canvas.drawCircle(fx, fy, 5.5f * dp, paint);
                    paint.setAlpha((int) (glow * 235));
                    canvas.drawCircle(fx, fy, 1.7f * dp, paint);
                }
                paint.setAlpha(255);
            }

            // 5. Render the 4 Squad Pedestals grounded solidly on the perspective meadow / orbital deck
            int[] drawOrder = {1, 2, 3, 0};
            float[] xFracs = {0.50f, 0.23f, 0.71f, 0.88f};
            float[] yFracs = {0.66f, 0.63f, 0.63f, 0.65f};
            float[] scales = {1.22f, 0.98f, 0.98f, 0.92f};

            for (int slotId : drawOrder) {
                float px = w * xFracs[slotId];
                float py = h * yFracs[slotId];
                float sc = scales[slotId];
                SlotMember m = squad[slotId];

                float padW = 48f * dp * sc, padH = 15f * dp * sc;
                // Soft contact shadow grounded into grass/deck
                paint.setStyle(Paint.Style.FILL);
                paint.setShader(new RadialGradient(px, py + 21f * dp, padW * 1.15f,
                        new int[]{Color.argb(165, 0, 0, 0), Color.TRANSPARENT},
                        new float[]{0.35f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawOval(px - padW * 1.15f, py + 11f * dp, px + padW * 1.15f, py + 11f * dp + padH * 1.65f, paint);
                paint.setShader(null);

                int ringCol = m.occupied ? (slotId == 0 ? Color.parseColor("#FACC15") : accentCol)
                        : Color.argb(125, 148, 163, 184);
                paint.setShader(new RadialGradient(px, py + 19f * dp, padW * 0.95f,
                        new int[]{Color.argb(m.occupied ? 64 : 26, Color.red(ringCol), Color.green(ringCol), Color.blue(ringCol)), Color.TRANSPARENT},
                        new float[]{0f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawOval(px - padW * 0.95f, py + 12f * dp, px + padW * 0.95f, py + 12f * dp + padH * 1.35f, paint);
                paint.setShader(null);

                strokePaint.setStrokeWidth(2.1f * dp);
                strokePaint.setColor(ringCol);
                canvas.drawOval(px - padW * 0.86f, py + 14f * dp, px + padW * 0.86f, py + 14f * dp + padH, strokePaint);

                slotTouchRects[slotId].set(px - 54f * dp, py - 62f * dp, px + 54f * dp, py + 44f * dp);

                if (m.occupied) {
                    float charR = 26f * dp * sc;
                    float faceAng = (float) (Math.PI * 0.5 + Math.sin(animPhase * 0.7f + slotId) * 0.16);
                    if (m.female) {
                        hairChains[slotId].update(px, py - 4f * dp, faceAng, charR, animPhase, isSpace);
                    }
                    charRenderer.drawCharacter(canvas, px, py - 4f * dp, charR, faceAng,
                            true, m.female, -1, Thrive2ndActivity.WEAPON_EAGLE,
                            0f, 0f, 0f, isSpace, isSpace, isNight,
                            animPhase, hairChains[slotId], (c, gx, gy, r, isP, wt) -> {
                                paint.setStyle(Paint.Style.FILL);
                                paint.setAlpha(255);
                                paint.setColor(Color.parseColor("#F59E0B"));
                                rect.set(gx, gy - r * 0.16f, gx + r * 0.90f, gy + r * 0.16f);
                                c.drawRoundRect(rect, 3f * dp, 3f * dp, paint);
                                paint.setColor(Color.parseColor("#E2E8F0"));
                                rect.set(gx + r * 0.65f, gy - r * 0.14f, gx + r * 1.60f, gy + r * 0.14f);
                                c.drawRect(rect, paint);
                            });

                    float labelY = py - charR - 34f * dp;
                    if (slotId == 0) drawCrownIcon(canvas, px, labelY - 22f * dp, 9f * dp);

                    textPaint.setShadowLayer(4.5f * dp, 0f, 1.5f * dp, Color.argb(220, 0, 0, 0));
                    textPaint.setTextSize(13.5f * dp);
                    textPaint.setColor(Color.WHITE);
                    String display = m.name + (slotId == mySlotId ? " (You)" : "");
                    canvas.drawText(display, px, labelY, textPaint);

                    String sub = (slotId == 0) ? "HOST" : (m.ready ? "Ready" : "Not Ready");
                    textPaint.setTextSize(11f * dp);
                    textPaint.setColor(slotId == 0 ? Color.parseColor("#FACC15")
                            : (m.ready ? Color.parseColor("#4ADE80") : Color.parseColor("#FB7185")));
                    canvas.drawText(sub, px, labelY + 15f * dp, textPaint);
                    textPaint.clearShadowLayer();
                } else {
                    float boxR = 20f * dp;
                    rect.set(px - boxR, py - boxR - 6f * dp, px + boxR, py + boxR - 6f * dp);
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(Color.argb(155, 10, 18, 34));
                    canvas.drawRoundRect(rect, 8f * dp, 8f * dp, paint);
                    strokePaint.setStrokeWidth(2.0f * dp);
                    strokePaint.setColor(isHost ? Color.WHITE : Color.argb(115, 148, 163, 184));
                    canvas.drawRoundRect(rect, 8f * dp, 8f * dp, strokePaint);

                    float cy = rect.centerY(), plusLen = 8f * dp;
                    strokePaint.setStrokeWidth(2.6f * dp);
                    strokePaint.setColor(isHost ? Color.parseColor("#38BDF8") : Color.argb(120, 148, 163, 184));
                    canvas.drawLine(px - plusLen, cy, px + plusLen, cy, strokePaint);
                    canvas.drawLine(px, cy - plusLen, px, cy + plusLen, strokePaint);

                    textPaint.setShadowLayer(3.5f * dp, 0f, 1f * dp, Color.argb(200, 0, 0, 0));
                    textPaint.setTextSize(10.5f * dp);
                    textPaint.setColor(Color.parseColor("#E2E8F0"));
                    canvas.drawText(isHost ? "Add Friend" : "Open Slot", px, py + 32f * dp, textPaint);
                    textPaint.clearShadowLayer();
                }
            }

            if (ThriveLobby.this.getVisibility() == VISIBLE) {
                postInvalidateOnAnimation();
            }
        }

        private void drawCrownIcon(Canvas canvas, float cx, float cy, float s) {
            path.reset();
            path.moveTo(cx - s, cy + s * 0.55f);
            path.lineTo(cx - s * 1.15f, cy - s * 0.45f);
            path.lineTo(cx - s * 0.42f, cy + s * 0.05f);
            path.lineTo(cx, cy - s * 0.72f);
            path.lineTo(cx + s * 0.42f, cy + s * 0.05f);
            path.lineTo(cx + s * 1.15f, cy - s * 0.45f);
            path.lineTo(cx + s, cy + s * 0.55f);
            path.close();
            paint.setStyle(Paint.Style.FILL);
            paint.setAlpha(255);
            paint.setColor(Color.parseColor("#FACC15"));
            canvas.drawPath(path, paint);
            strokePaint.setStrokeWidth(1.2f * dp);
            strokePaint.setColor(Color.parseColor("#78350F"));
            canvas.drawPath(path, strokePaint);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (event.getAction() == MotionEvent.ACTION_UP) {
                float x = event.getX(), y = event.getY();
                for (int slotId = 1; slotId <= 3; slotId++) {
                    if (slotTouchRects[slotId].contains(x, y)) {
                        if (isHost) {
                            if (!squad[slotId].occupied) {
                                showConnectModal(slotId, true);
                            } else {
                                final int targetSlot = slotId;
                                LinearLayout card = openModalCard(squad[slotId].name, 310);
                                card.addView(makeLabel("Remove this friend from your squad?"));
                                LinearLayout row = new LinearLayout(getContext());
                                row.setOrientation(LinearLayout.HORIZONTAL);
                                row.setGravity(Gravity.END);
                                TextView bNo = makeChip("Cancel", panelBg, panelStroke, textMain, 13f);
                                LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams((int) (88 * dp), (int) (38 * dp));
                                nLp.rightMargin = (int) (8 * dp);
                                bNo.setLayoutParams(nLp);
                                bNo.setOnClickListener(v -> closeModal());
                                row.addView(bNo);
                                TextView bKick = makeChip("Remove", dangerBg, dangerText, dangerText, 13f);
                                bKick.setLayoutParams(new LinearLayout.LayoutParams((int) (96 * dp), (int) (38 * dp)));
                                bKick.setOnClickListener(v -> {
                                    closeModal();
                                    if (callback != null) callback.onKickSlot(targetSlot);
                                });
                                row.addView(bKick);
                                card.addView(row);
                            }
                            return true;
                        }
                    }
                }
                if (slotTouchRects[mySlotId].contains(x, y)) {
                    showEditNameModal();
                    return true;
                }
            }
            return true;
        }
    }
}