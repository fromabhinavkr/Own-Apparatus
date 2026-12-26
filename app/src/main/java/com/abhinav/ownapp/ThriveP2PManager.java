package com.abhinav.ownapp;

import android.os.Handler;
import android.os.Looper;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@SuppressWarnings("all")
public class ThriveP2PManager {

    public static final int MAX_FRIENDS = 3; // Slots 1, 2, 3 on Host; Slot 0 = Host on Client

    public interface P2PListener {
        void onRoomCodeReady(String roomCode);
        void onStatusChanged(String status);
        void onPeerConnected(int peerId);
        void onPacketReceived(int peerId, String message);
        void onPeerDisconnected(int peerId, String reason);
        void onHostClosedLobby();
    }

    private static class PeerSlot {
        final int peerId;
        volatile String peerTag = null;
        volatile InetAddress pubAddr, lanAddr, pubAddr6, activeAddr;
        volatile int pubPort, lanPort, pubPort6, activePort;
        volatile boolean peerSymmetric = false;
        volatile int peerPortDelta = 0, sprayIdx = 0;
        volatile boolean punching = false, connected = false, remindedWaiting = false;
        volatile long punchStartMs = 0L, lastRecvMs = 0L;

        PeerSlot(int id) { this.peerId = id; }

        void clear() {
            peerTag = null;
            pubAddr = null; lanAddr = null; pubAddr6 = null; activeAddr = null;
            pubPort = 0; lanPort = 0; pubPort6 = 0; activePort = 0;
            peerSymmetric = false; peerPortDelta = 0; sprayIdx = 0;
            punching = false; connected = false; remindedWaiting = false;
            punchStartMs = 0L; lastRecvMs = 0L;
        }
    }

    private static final String[][] STUN_SERVERS = {
            {"stun.l.google.com", "19302"},
            {"stun1.l.google.com", "19302"},
            {"stun2.l.google.com", "19302"},
            {"stun.cloudflare.com", "3478"}
    };
    private static final int STUN_MAGIC_COOKIE = 0x2112A442;
    private static final String BASE32_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final long PUNCH_TIMEOUT_MS = 90_000L;

    // Gentle offset sweep for sequential Symmetric NAT <-> Port-Restricted Cone NAT
    private static final int[] SPRAY_OFFSETS = {
            1, 2, 3, 4, 5, 6, 7, 8, -1, -2,
            9, 10, 11, 12, 13, 14, 15, 16, -3, -4,
            17, 18, 19, 20, 21, 22, 23, 24, -5, -6,
            25, 26, 27, 28, 29, 30, 31, 32, -7, -8,
            34, 36, 38, 40, 42, 44, 46, 48, 52, 56, 60, 64, -10, -12, -16
    };

    private final P2PListener listener;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService sendExecutor = Executors.newSingleThreadExecutor();
    private final PeerSlot[] slots = { new PeerSlot(0), new PeerSlot(1), new PeerSlot(2), new PeerSlot(3) };
    private final String localNodeTag;

    private volatile DatagramSocket socket;
    private Thread recvThread, punchThread;

    private volatile boolean running = false;
    private volatile boolean asHost = true;

    // Discovery results
    private volatile byte[] myPubIpv4 = null, myPubIpv4Probe2 = null, myPubIpv6 = null;
    private volatile int myPubPort4 = 0, myPubPort4Probe2 = 0, myPubPort6 = 0;
    private volatile boolean mySymmetricIpv4 = false;
    private volatile int myPortDelta = 0;
    private volatile String myRoomCode = null;

    // 0 = keepalive, 1 = IPv4 probe 1, 2 = IPv4 probe 2 (NAT check), 3 = IPv6 probe
    private volatile int stunProbeMode = 0;
    private volatile byte[] activeTxnId = null;

    public ThriveP2PManager(P2PListener listener) {
        this.listener = listener;
        int rnd = new SecureRandom().nextInt(0xFFFF);
        this.localNodeTag = String.format(Locale.US, "%04X", rnd);
    }

    public boolean isRunning() { return running && socket != null && !socket.isClosed(); }
    public String getMyRoomCode() { return myRoomCode; }

    public boolean isPeerConnected(int peerId) {
        return peerId >= 0 && peerId <= MAX_FRIENDS && slots[peerId].connected && slots[peerId].activeAddr != null;
    }

    public int getConnectedFriendCount() {
        int count = 0;
        for (int i = 1; i <= MAX_FRIENDS; i++) if (slots[i].connected) count++;
        return count;
    }

    public void discoverStunCode(boolean hostMode) {
        close();
        this.asHost = hostMode;
        this.running = true;
        postStatus("Setting up room...");

        new Thread(() -> {
            try {
                // Dual-stack UDP socket: handles both IPv4 & IPv6 on the same port
                DatagramSocket sock = new DatagramSocket(0);
                sock.setSoTimeout(300);
                this.socket = sock;
                startReceiveLoop();

                // 1. Primary IPv4 STUN discovery
                boolean stun4Ok = false;
                int primaryIdx = -1;
                for (int i = 0; i < STUN_SERVERS.length; i++) {
                    if (!running) return;
                    stunProbeMode = 1;
                    int sPort = Integer.parseInt(STUN_SERVERS[i][1]);
                    if (sendStunBindingRequest(STUN_SERVERS[i][0], sPort, false)) {
                        long waitUntil = System.currentTimeMillis() + 1200L;
                        while (running && myPubIpv4 == null && System.currentTimeMillis() < waitUntil) {
                            Thread.sleep(30);
                        }
                        if (myPubIpv4 != null) { stun4Ok = true; primaryIdx = i; break; }
                    }
                }

                // 2. Secondary IPv4 STUN probe (detects Symmetric NAT + port stride)
                if (stun4Ok && running) {
                    int secondIdx = (primaryIdx + 1) % STUN_SERVERS.length;
                    stunProbeMode = 2;
                    int sPort = Integer.parseInt(STUN_SERVERS[secondIdx][1]);
                    if (sendStunBindingRequest(STUN_SERVERS[secondIdx][0], sPort, false)) {
                        long waitUntil = System.currentTimeMillis() + 900L;
                        while (running && myPubPort4Probe2 == 0 && System.currentTimeMillis() < waitUntil) {
                            Thread.sleep(30);
                        }
                        if (myPubPort4Probe2 > 0) {
                            int diff = myPubPort4Probe2 - myPubPort4;
                            mySymmetricIpv4 = (diff != 0);
                            myPortDelta = Math.max(-64, Math.min(64, diff));
                        }
                    }
                }

                // 3. IPv6 STUN discovery (bypasses mobile CGNAT on Jio/Airtel/Vi 4G/5G & Fiber!)
                for (int i = 0; i < STUN_SERVERS.length && running; i++) {
                    stunProbeMode = 3;
                    int sPort = Integer.parseInt(STUN_SERVERS[i][1]);
                    if (sendStunBindingRequest(STUN_SERVERS[i][0], sPort, true)) {
                        long waitUntil = System.currentTimeMillis() + 950L;
                        while (running && myPubIpv6 == null && System.currentTimeMillis() < waitUntil) {
                            Thread.sleep(30);
                        }
                        if (myPubIpv6 != null) break;
                    }
                }
                stunProbeMode = 0;

                if (!running) return;
                int localPort = sock.getLocalPort();
                if (myPubIpv6 == null) {
                    byte[] localGlobal6 = getGlobalIpv6Bytes();
                    if (localGlobal6 != null) {
                        myPubIpv6 = localGlobal6;
                        myPubPort6 = localPort;
                    }
                }

                byte[] lan4 = parseIpv4Bytes(getLocalIpv4());
                byte[] pub4 = (stun4Ok && myPubIpv4 != null) ? myPubIpv4 : lan4;
                int pubP4 = (stun4Ok && myPubPort4 > 0) ? myPubPort4 : localPort;

                myRoomCode = encodeRoomCodeV2(pub4, pubP4, lan4, localPort,
                        myPubIpv6, myPubPort6, mySymmetricIpv4, myPortDelta, stun4Ok);

                startPunchAndKeepaliveLoop();

                String readyMsg;
                if (stun4Ok || myPubIpv6 != null) {
                    readyMsg = asHost
                            ? "Room ready — share code & tap [+] to add friend's code"
                            : "Ready — share your code & paste Host's code to join";
                } else {
                    readyMsg = asHost
                            ? "Local Wi-Fi ready — share code with friend"
                            : "Local Wi-Fi ready — paste Host's code to join";
                }
                postStatus(readyMsg);
                final String code = myRoomCode;
                mainHandler.post(() -> { if (listener != null) listener.onRoomCodeReady(code); });
            } catch (Exception e) {
                postStatus("Network error: " + e.getMessage());
            }
        }).start();
    }

    /** Host calls with slotId 1..3; Client calls with slotId 0. */
    public boolean connectToPeerInSlot(int slotId, String rawCode) {
        if (!running || socket == null || socket.isClosed()) {
            postStatus("Room still initializing...");
            return false;
        }
        if (slotId < 0 || slotId > MAX_FRIENDS) return false;

        PeerSlot slot = slots[slotId];
        slot.clear();
        if (!decodeIntoSlot(rawCode, slot)) {
            postStatus("Invalid invite code — check and retry");
            return false;
        }

        slot.punching = true;
        slot.punchStartMs = System.currentTimeMillis();
        postStatus(asHost
                ? ("Connecting to Slot " + slotId + "... (friend must also tap Join)")
                : "Connecting to Host... (Host must also add your code)");
        return true;
    }

    public void sendToPeer(final int peerId, final String msg) {
        if (!running || socket == null || socket.isClosed() || peerId < 0 || peerId > MAX_FRIENDS) return;
        final PeerSlot s = slots[peerId];
        if (!s.connected || s.activeAddr == null) return;
        sendExecutor.execute(() -> {
            DatagramSocket sock = this.socket;
            if (running && sock != null && !sock.isClosed() && s.connected && s.activeAddr != null) {
                trySend(sock, msg, s.activeAddr, s.activePort);
            }
        });
    }

    public void broadcast(final String msg) {
        if (!running || socket == null || socket.isClosed()) return;
        sendExecutor.execute(() -> {
            DatagramSocket sock = this.socket;
            if (!running || sock == null || sock.isClosed()) return;
            int start = asHost ? 1 : 0;
            int end = asHost ? MAX_FRIENDS : 0;
            for (int i = start; i <= end; i++) {
                PeerSlot s = slots[i];
                if (s.connected && s.activeAddr != null) {
                    trySend(sock, msg, s.activeAddr, s.activePort);
                }
            }
        });
    }

    public void disconnectPeer(int peerId) {
        if (peerId < 0 || peerId > MAX_FRIENDS) return;
        PeerSlot s = slots[peerId];
        if (s.connected && s.activeAddr != null) {
            final DatagramSocket sock = this.socket;
            final InetAddress a = s.activeAddr;
            final int p = s.activePort;
            sendExecutor.execute(() -> {
                if (sock != null && !sock.isClosed()) {
                    trySend(sock, "BYE", a, p);
                    trySend(sock, "BYE", a, p);
                }
            });
        }
        s.clear();
    }

    public void closeAsHost() {
        final DatagramSocket oldSock = this.socket;
        final InetAddress[] addrs = new InetAddress[MAX_FRIENDS + 1];
        final int[] ports = new int[MAX_FRIENDS + 1];
        for (int i = 1; i <= MAX_FRIENDS; i++) {
            if (slots[i].connected && slots[i].activeAddr != null) {
                addrs[i] = slots[i].activeAddr;
                ports[i] = slots[i].activePort;
            }
        }
        detachStateWithoutClosingSocket();
        if (oldSock != null && !oldSock.isClosed()) {
            new Thread(() -> {
                try {
                    for (int i = 1; i <= MAX_FRIENDS; i++) {
                        if (addrs[i] != null && ports[i] > 0) {
                            trySend(oldSock, "HOST_LEFT", addrs[i], ports[i]);
                            trySend(oldSock, "HOST_LEFT", addrs[i], ports[i]);
                        }
                    }
                } finally {
                    try { oldSock.close(); } catch (Exception ignored) {}
                }
            }).start();
        }
    }

    public void closeAsClient() {
        final DatagramSocket oldSock = this.socket;
        final InetAddress hostAddr = slots[0].connected ? slots[0].activeAddr : null;
        final int hostPort = slots[0].activePort;
        detachStateWithoutClosingSocket();
        if (oldSock != null && !oldSock.isClosed()) {
            new Thread(() -> {
                try {
                    if (hostAddr != null && hostPort > 0) {
                        trySend(oldSock, "BYE", hostAddr, hostPort);
                        trySend(oldSock, "BYE", hostAddr, hostPort);
                    }
                } finally {
                    try { oldSock.close(); } catch (Exception ignored) {}
                }
            }).start();
        }
    }

    public void close() {
        DatagramSocket oldSock = this.socket;
        detachStateWithoutClosingSocket();
        if (oldSock != null) {
            try { oldSock.close(); } catch (Exception ignored) {}
        }
    }

    private void detachStateWithoutClosingSocket() {
        running = false;
        myPubIpv4 = null; myPubIpv4Probe2 = null; myPubIpv6 = null;
        myPubPort4 = 0; myPubPort4Probe2 = 0; myPubPort6 = 0;
        mySymmetricIpv4 = false; myPortDelta = 0; myRoomCode = null;
        stunProbeMode = 0;
        for (PeerSlot s : slots) s.clear();
        if (punchThread != null) { punchThread.interrupt(); punchThread = null; }
        this.socket = null;
        if (recvThread != null) { recvThread.interrupt(); recvThread = null; }
    }

    private void startPunchAndKeepaliveLoop() {
        if (punchThread != null) punchThread.interrupt();
        punchThread = new Thread(() -> {
            long lastPingMs = System.currentTimeMillis();
            long lastKeepaliveMs = System.currentTimeMillis();
            String punchPayload = "PUNCH|" + localNodeTag;

            while (running && socket != null && !socket.isClosed()) {
                try {
                    DatagramSocket sock = this.socket;
                    if (sock == null || sock.isClosed()) break;
                    long now = System.currentTimeMillis();
                    int start = asHost ? 1 : 0;
                    int end = asHost ? MAX_FRIENDS : 0;

                    for (int i = start; i <= end; i++) {
                        PeerSlot s = slots[i];
                        if (s.punching && !s.connected) {
                            long elapsed = now - s.punchStartMs;
                            if (elapsed > PUNCH_TIMEOUT_MS) {
                                s.punching = false;
                                postStatus("Could not connect — try Wi-Fi on at least one phone");
                                continue;
                            }
                            if (!s.remindedWaiting && elapsed > 12_000L) {
                                s.remindedWaiting = true;
                                postStatus(asHost
                                        ? "Still connecting — make sure friend pasted your code"
                                        : "Still connecting — make sure Host added your code");
                            }

                            // 1. Direct IPv6 punch (often connects instantly across 100+ km on mobile data/fiber)
                            if (s.pubAddr6 != null && s.pubPort6 > 0) {
                                trySend(sock, punchPayload, s.pubAddr6, s.pubPort6);
                            }
                            // 2. Primary IPv4 public punch
                            if (s.pubAddr != null && s.pubPort > 0) {
                                trySend(sock, punchPayload, s.pubAddr, s.pubPort);
                            }
                            // 3. Same-network LAN punch
                            if (s.lanAddr != null && s.lanPort > 0 && !s.lanAddr.equals(s.pubAddr)) {
                                trySend(sock, punchPayload, s.lanAddr, s.lanPort);
                            }

                            // 4. Smart port-window spraying for Symmetric NAT <-> Port-Restricted Wi-Fi
                            if (s.pubAddr != null && s.pubPort > 0
                                    && (s.peerSymmetric || mySymmetricIpv4 || elapsed > 2000L)) {
                                if (s.peerPortDelta != 0) {
                                    int pred = s.pubPort + s.peerPortDelta;
                                    if (pred >= 1024 && pred <= 65535) trySend(sock, punchPayload, s.pubAddr, pred);
                                }
                                for (int k = 0; k < 5; k++) {
                                    int offset = SPRAY_OFFSETS[s.sprayIdx % SPRAY_OFFSETS.length];
                                    s.sprayIdx++;
                                    int probePort = s.pubPort + offset;
                                    if (probePort >= 1024 && probePort <= 65535) {
                                        trySend(sock, punchPayload, s.pubAddr, probePort);
                                    }
                                }
                            }
                        } else if (s.connected) {
                            if (now - lastPingMs >= 1400L && s.activeAddr != null) {
                                trySend(sock, "PING", s.activeAddr, s.activePort);
                            }
                            if (s.lastRecvMs > 0L && now - s.lastRecvMs > 12_000L) {
                                int pid = s.peerId;
                                s.clear();
                                if (!asHost) {
                                    mainHandler.post(() -> { if (listener != null) listener.onHostClosedLobby(); });
                                } else {
                                    mainHandler.post(() -> { if (listener != null) listener.onPeerDisconnected(pid, "Connection timed out"); });
                                }
                            }
                        }
                    }

                    if (now - lastPingMs >= 1400L) lastPingMs = now;

                    // Keep BOTH Host & Client NAT pinholes alive every 9s (survives WhatsApp app-switching!)
                    if (now - lastKeepaliveMs > 9_000L) {
                        lastKeepaliveMs = now;
                        stunProbeMode = 0;
                        sendStunBindingRequest(STUN_SERVERS[0][0], Integer.parseInt(STUN_SERVERS[0][1]), false);
                        if (myPubIpv6 != null) {
                            sendStunBindingRequest(STUN_SERVERS[0][0], Integer.parseInt(STUN_SERVERS[0][1]), true);
                        }
                    }
                    Thread.sleep(140);
                } catch (InterruptedException ie) {
                    break;
                } catch (Exception ignored) {}
            }
        });
        punchThread.start();
    }

    private void startReceiveLoop() {
        recvThread = new Thread(() -> {
            byte[] buf = new byte[2048];
            DatagramPacket pkt = new DatagramPacket(buf, buf.length);

            while (running && socket != null && !socket.isClosed()) {
                try {
                    DatagramSocket sock = this.socket;
                    if (sock == null || sock.isClosed()) break;
                    pkt.setLength(buf.length);
                    sock.receive(pkt);
                    int len = pkt.getLength();
                    if (len <= 0) continue;

                    // 1. RFC 5389 STUN Binding Response
                    if (len >= 20 && (buf[0] & 0xFF) == 0x01 && (buf[1] & 0xFF) == 0x01
                            && readInt32(buf, 4) == STUN_MAGIC_COOKIE) {
                        parseStunResponse(buf, len);
                        continue;
                    }

                    String msg = new String(buf, 0, len, StandardCharsets.UTF_8);
                    boolean isPunch = msg.equals("PUNCH") || msg.startsWith("PUNCH|");
                    boolean isPunchAck = msg.equals("PUNCH_ACK") || msg.startsWith("PUNCH_ACK|");
                    String remoteTag = null;
                    if (isPunch && msg.length() > 6) remoteTag = msg.substring(6);
                    else if (isPunchAck && msg.length() > 10) remoteTag = msg.substring(10);

                    PeerSlot matched = findOrBindSlot(pkt.getAddress(), pkt.getPort(), isPunch || isPunchAck, remoteTag);
                    if (matched == null) continue;

                    matched.lastRecvMs = System.currentTimeMillis();
                    if (remoteTag != null && !remoteTag.isEmpty()) matched.peerTag = remoteTag;

                    if (isPunch) {
                        bindEndpoint(matched, pkt.getAddress(), pkt.getPort());
                        // Send 3 quick ACKs so one lost internet packet cannot stall the peer
                        String ack = "PUNCH_ACK|" + localNodeTag;
                        trySend(sock, ack, pkt.getAddress(), pkt.getPort());
                        trySend(sock, ack, pkt.getAddress(), pkt.getPort());
                        trySend(sock, ack, pkt.getAddress(), pkt.getPort());
                        notifyConnectedOnce(matched);
                    } else if (isPunchAck) {
                        bindEndpoint(matched, pkt.getAddress(), pkt.getPort());
                        notifyConnectedOnce(matched);
                    } else if ("PING".equals(msg)) {
                        trySend(sock, "PONG", pkt.getAddress(), pkt.getPort());
                        if (!matched.connected) {
                            bindEndpoint(matched, pkt.getAddress(), pkt.getPort());
                            notifyConnectedOnce(matched);
                        }
                    } else if ("PONG".equals(msg)) {
                        if (!matched.connected) {
                            bindEndpoint(matched, pkt.getAddress(), pkt.getPort());
                            notifyConnectedOnce(matched);
                        }
                    } else if ("HOST_LEFT".equals(msg)) {
                        if (!asHost) {
                            close();
                            mainHandler.post(() -> { if (listener != null) listener.onHostClosedLobby(); });
                        }
                    } else if ("BYE".equals(msg)) {
                        int pid = matched.peerId;
                        matched.clear();
                        if (!asHost) {
                            close();
                            mainHandler.post(() -> { if (listener != null) listener.onHostClosedLobby(); });
                        } else {
                            mainHandler.post(() -> { if (listener != null) listener.onPeerDisconnected(pid, "Left the squad"); });
                        }
                    } else {
                        if (!matched.connected) {
                            bindEndpoint(matched, pkt.getAddress(), pkt.getPort());
                            notifyConnectedOnce(matched);
                        }
                        if (listener != null) listener.onPacketReceived(matched.peerId, msg);
                    }
                } catch (java.net.SocketTimeoutException ignored) {
                } catch (Exception e) {
                    if (!running) break;
                }
            }
        });
        recvThread.start();
    }

    private PeerSlot findOrBindSlot(InetAddress addr, int port, boolean isHandshake, String remoteTag) {
        if (!asHost) return slots[0];

        // 0. Match by unique session tag first (prevents IPv6 + IPv4 + LAN from taking 2 slots)
        if (remoteTag != null && !remoteTag.isEmpty()) {
            for (int i = 1; i <= MAX_FRIENDS; i++) {
                if (remoteTag.equals(slots[i].peerTag)) return slots[i];
            }
        }
        // 1. Exact active endpoint match
        for (int i = 1; i <= MAX_FRIENDS; i++) {
            PeerSlot s = slots[i];
            if (s.activeAddr != null && s.activeAddr.equals(addr) && s.activePort == port) return s;
        }
        // 2. Exact pub/lan/IPv6 match on any punching slot
        for (int i = 1; i <= MAX_FRIENDS; i++) {
            PeerSlot s = slots[i];
            if (s.punching) {
                if ((s.pubAddr != null && s.pubAddr.equals(addr) && s.pubPort == port)
                        || (s.pubAddr6 != null && s.pubAddr6.equals(addr) && s.pubPort6 == port)
                        || (s.lanAddr != null && s.lanAddr.equals(addr) && s.lanPort == port)) return s;
            }
        }
        // 3. IP-only match on punching slot (handles Symmetric NAT port remap!)
        for (int i = 1; i <= MAX_FRIENDS; i++) {
            PeerSlot s = slots[i];
            if (s.punching && ((s.pubAddr != null && s.pubAddr.equals(addr))
                    || (s.pubAddr6 != null && s.pubAddr6.equals(addr))
                    || (s.lanAddr != null && s.lanAddr.equals(addr)))) {
                return s;
            }
        }
        // 4. First currently punching slot
        for (int i = 1; i <= MAX_FRIENDS; i++) {
            if (slots[i].punching && !slots[i].connected) return slots[i];
        }
        // 5. Auto-accept incoming PUNCH into first open friend slot
        if (isHandshake) {
            for (int i = 1; i <= MAX_FRIENDS; i++) {
                if (!slots[i].connected) return slots[i];
            }
        }
        return null;
    }

    private void bindEndpoint(PeerSlot s, InetAddress addr, int port) {
        s.activeAddr = addr;
        s.activePort = port;
    }

    private void notifyConnectedOnce(PeerSlot s) {
        if (!s.connected) {
            s.connected = true;
            s.punching = false;
            s.lastRecvMs = System.currentTimeMillis();
            final int pid = s.peerId;
            postStatus(asHost ? ("Friend joined Slot " + pid + "!") : "Joined Host's squad!");
            mainHandler.post(() -> { if (listener != null) listener.onPeerConnected(pid); });
        }
    }

    private void trySend(DatagramSocket sock, String text, InetAddress addr, int port) {
        if (sock == null || sock.isClosed() || addr == null || port <= 0) return;
        try {
            byte[] data = text.getBytes(StandardCharsets.UTF_8);
            sock.send(new DatagramPacket(data, data.length, addr, port));
        } catch (Exception ignored) {}
    }

    private boolean sendStunBindingRequest(String host, int port, boolean useIpv6) {
        try {
            DatagramSocket sock = this.socket;
            if (sock == null || sock.isClosed()) return false;

            InetAddress target = null;
            for (InetAddress candidate : InetAddress.getAllByName(host)) {
                if (useIpv6 && candidate instanceof Inet6Address) { target = candidate; break; }
                if (!useIpv6 && candidate instanceof Inet4Address) { target = candidate; break; }
            }
            if (target == null) return false;

            byte[] req = new byte[20];
            req[0] = 0x00; req[1] = 0x01; req[2] = 0x00; req[3] = 0x00;
            req[4] = 0x21; req[5] = 0x12; req[6] = (byte) 0xA4; req[7] = 0x42;
            byte[] txn = new byte[12];
            new SecureRandom().nextBytes(txn);
            System.arraycopy(txn, 0, req, 8, 12);
            if (stunProbeMode != 0) activeTxnId = txn;

            sock.send(new DatagramPacket(req, req.length, target, port));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private void parseStunResponse(byte[] buf, int len) {
        int mode = stunProbeMode;
        if (mode == 0) return; // Keepalive response — NAT already refreshed
        if (activeTxnId != null && !Arrays.equals(activeTxnId, Arrays.copyOfRange(buf, 8, 20))) return;

        int pos = 20;
        while (pos + 4 <= len) {
            int attrType = ((buf[pos] & 0xFF) << 8) | (buf[pos + 1] & 0xFF);
            int attrLen = ((buf[pos + 2] & 0xFF) << 8) | (buf[pos + 3] & 0xFF);
            pos += 4;
            if (pos + attrLen > len) break;

            if (attrType == 0x0020 && attrLen >= 8) {
                int family = buf[pos + 1] & 0xFF;
                int mappedPort = (((buf[pos + 2] & 0xFF) << 8) | (buf[pos + 3] & 0xFF)) ^ (STUN_MAGIC_COOKIE >>> 16);
                if (family == 0x01) {
                    byte[] ip4 = new byte[4];
                    for (int k = 0; k < 4; k++) ip4[k] = (byte) (buf[pos + 4 + k] ^ buf[4 + k]);
                    if (mode == 1) { myPubIpv4 = ip4; myPubPort4 = mappedPort; }
                    else if (mode == 2) { myPubIpv4Probe2 = ip4; myPubPort4Probe2 = mappedPort; }
                    return;
                } else if (family == 0x02 && attrLen >= 20 && mode == 3) {
                    byte[] ip6 = new byte[16];
                    for (int k = 0; k < 16; k++) ip6[k] = (byte) (buf[pos + 4 + k] ^ buf[4 + k]);
                    myPubIpv6 = ip6;
                    myPubPort6 = mappedPort;
                    return;
                }
            } else if (attrType == 0x0001 && attrLen >= 8) {
                int family = buf[pos + 1] & 0xFF;
                int mappedPort = ((buf[pos + 2] & 0xFF) << 8) | (buf[pos + 3] & 0xFF);
                if (family == 0x01) {
                    byte[] ip4 = Arrays.copyOfRange(buf, pos + 4, pos + 8);
                    if (mode == 1) { myPubIpv4 = ip4; myPubPort4 = mappedPort; }
                    else if (mode == 2) { myPubIpv4Probe2 = ip4; myPubPort4Probe2 = mappedPort; }
                } else if (family == 0x02 && attrLen >= 20 && mode == 3) {
                    myPubIpv6 = Arrays.copyOfRange(buf, pos + 4, pos + 20);
                    myPubPort6 = mappedPort;
                }
            }
            pos += ((attrLen + 3) & ~3);
        }
    }

    // =========================================================================
    // WHATSAPP-SAFE BASE32 ROOM CODE (SUPPORTS IPv4 + IPv6 + NAT HINTS + LEGACY)
    // =========================================================================
    private static String encodeRoomCodeV2(byte[] pub4, int pubP4, byte[] lan4, int lanP4,
                                           byte[] pub6, int pubP6, boolean isSym, int delta, boolean hasStun4) {
        boolean hasV6 = (pub6 != null && pub6.length == 16 && pubP6 > 0);
        byte[] raw = new byte[hasV6 ? 32 : 14];
        raw[0] = (byte) ((isSym ? 1 : 0) | (hasV6 ? 2 : 0) | (hasStun4 ? 4 : 0));
        raw[1] = (byte) Math.max(-127, Math.min(127, delta));
        System.arraycopy(pub4, 0, raw, 2, 4);
        raw[6] = (byte) ((pubP4 >>> 8) & 0xFF); raw[7] = (byte) (pubP4 & 0xFF);
        System.arraycopy(lan4, 0, raw, 8, 4);
        raw[12] = (byte) ((lanP4 >>> 8) & 0xFF); raw[13] = (byte) (lanP4 & 0xFF);
        if (hasV6) {
            System.arraycopy(pub6, 0, raw, 14, 16);
            raw[30] = (byte) ((pubP6 >>> 8) & 0xFF); raw[31] = (byte) (pubP6 & 0xFF);
        }
        return "TH2-" + encodeBase32(raw);
    }

    private static boolean decodeIntoSlot(String rawCode, PeerSlot slot) {
        if (rawCode == null) return false;
        String clean = rawCode.trim().toUpperCase(Locale.US).replaceAll("\\s+", "");
        try {
            if (clean.startsWith("TH2-")) {
                byte[] b = decodeBase32(clean.substring(4));
                if (b == null || b.length < 14) return false;
                int flags = b[0] & 0xFF;
                slot.peerSymmetric = (flags & 1) != 0;
                boolean hasV6 = (flags & 2) != 0;
                slot.peerPortDelta = b[1]; // signed byte
                slot.pubAddr = InetAddress.getByAddress(Arrays.copyOfRange(b, 2, 6));
                slot.pubPort = ((b[6] & 0xFF) << 8) | (b[7] & 0xFF);
                slot.lanAddr = InetAddress.getByAddress(Arrays.copyOfRange(b, 8, 12));
                slot.lanPort = ((b[12] & 0xFF) << 8) | (b[13] & 0xFF);
                if (hasV6 && b.length >= 32) {
                    slot.pubAddr6 = InetAddress.getByAddress(Arrays.copyOfRange(b, 14, 30));
                    slot.pubPort6 = ((b[30] & 0xFF) << 8) | (b[31] & 0xFF);
                }
                return slot.pubPort > 0 || slot.pubPort6 > 0;
            }
            // Legacy TH-<hex>-<port>-<hex>-<port> fallback
            String[] parts = clean.split("-");
            if (parts.length == 5 && "TH".equals(parts[0])) {
                slot.pubAddr = InetAddress.getByAddress(hexToBytes4(parts[1]));
                slot.pubPort = Integer.parseInt(parts[2], 16);
                slot.lanAddr = InetAddress.getByAddress(hexToBytes4(parts[3]));
                slot.lanPort = Integer.parseInt(parts[4], 16);
                return slot.pubPort > 0;
            }
        } catch (Exception ignored) {}
        return false;
    }

    private static String encodeBase32(byte[] data) {
        StringBuilder sb = new StringBuilder((data.length * 8 + 4) / 5);
        int bitBuf = 0, bitCount = 0;
        for (byte by : data) {
            bitBuf = (bitBuf << 8) | (by & 0xFF);
            bitCount += 8;
            while (bitCount >= 5) {
                bitCount -= 5;
                sb.append(BASE32_CHARS.charAt((bitBuf >>> bitCount) & 31));
            }
        }
        if (bitCount > 0) sb.append(BASE32_CHARS.charAt((bitBuf << (5 - bitCount)) & 31));
        return sb.toString();
    }

    private static byte[] decodeBase32(String str) {
        if (str == null || str.isEmpty()) return null;
        int bitBuf = 0, bitCount = 0;
        byte[] out = new byte[(str.length() * 5) / 8];
        int outIdx = 0;
        for (int i = 0; i < str.length(); i++) {
            int val = BASE32_CHARS.indexOf(str.charAt(i));
            if (val < 0) return null;
            bitBuf = (bitBuf << 5) | val;
            bitCount += 5;
            if (bitCount >= 8) {
                bitCount -= 8;
                if (outIdx < out.length) out[outIdx++] = (byte) ((bitBuf >>> bitCount) & 0xFF);
            }
        }
        return out;
    }

    private static byte[] hexToBytes4(String hex) {
        if (hex == null || hex.length() != 8) throw new IllegalArgumentException();
        return new byte[]{
                (byte) Integer.parseInt(hex.substring(0, 2), 16),
                (byte) Integer.parseInt(hex.substring(2, 4), 16),
                (byte) Integer.parseInt(hex.substring(4, 6), 16),
                (byte) Integer.parseInt(hex.substring(6, 8), 16)
        };
    }

    private static byte[] parseIpv4Bytes(String ip) {
        String[] o = ip.split("\\.");
        if (o.length != 4) return new byte[]{127, 0, 0, 1};
        return new byte[]{
                (byte) Integer.parseInt(o[0]), (byte) Integer.parseInt(o[1]),
                (byte) Integer.parseInt(o[2]), (byte) Integer.parseInt(o[3])
        };
    }

    private static int readInt32(byte[] b, int off) {
        return ((b[off] & 0xFF) << 24) | ((b[off + 1] & 0xFF) << 16)
                | ((b[off + 2] & 0xFF) << 8) | (b[off + 3] & 0xFF);
    }

    private static String getLocalIpv4() {
        String fallback = "127.0.0.1";
        try {
            Enumeration<NetworkInterface> ifaces = NetworkInterface.getNetworkInterfaces();
            while (ifaces != null && ifaces.hasMoreElements()) {
                NetworkInterface ni = ifaces.nextElement();
                if (!ni.isUp() || ni.isLoopback()) continue;
                String name = ni.getName() != null ? ni.getName().toLowerCase(Locale.US) : "";
                Enumeration<InetAddress> addrs = ni.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress a = addrs.nextElement();
                    if (a instanceof Inet4Address && !a.isLoopbackAddress()) {
                        String ip = a.getHostAddress();
                        if (name.startsWith("wlan") || name.startsWith("ap") || name.startsWith("swlan")) return ip;
                        if ("127.0.0.1".equals(fallback)) fallback = ip;
                    }
                }
            }
        } catch (Exception ignored) {}
        return fallback;
    }

    private static byte[] getGlobalIpv6Bytes() {
        try {
            Enumeration<NetworkInterface> ifaces = NetworkInterface.getNetworkInterfaces();
            while (ifaces != null && ifaces.hasMoreElements()) {
                NetworkInterface ni = ifaces.nextElement();
                if (!ni.isUp() || ni.isLoopback()) continue;
                Enumeration<InetAddress> addrs = ni.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress a = addrs.nextElement();
                    if (a instanceof Inet6Address && !a.isLoopbackAddress() && !a.isLinkLocalAddress() && !a.isSiteLocalAddress()) {
                        byte[] raw = a.getAddress();
                        // Global unicast IPv6 (2000::/3)
                        if (raw != null && raw.length == 16 && (raw[0] & 0xE0) == 0x20) return raw;
                    }
                }
            }
        } catch (Exception ignored) {}
        return null;
    }

    private void postStatus(String status) {
        mainHandler.post(() -> { if (listener != null) listener.onStatusChanged(status); });
    }
}