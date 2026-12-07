package io.github.rafaelrr5.chatchaos.twitch;

import io.github.rafaelrr5.chatchaos.ChatChaos;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ThreadLocalRandom;
import javax.net.ssl.SSLSocketFactory;

/**
 * Reads a Twitch channel's chat anonymously (no account, no token: read-only "justinfan" login).
 * Runs on its own thread, reconnects with backoff, and hands events to the server thread through a queue.
 */
public final class TwitchClient implements Runnable {
	public static final String HOST = "irc.chat.twitch.tv";
	public static final int TLS_PORT = 6697;
	static final int MAX_QUEUE = 500;

	private final String channel;
	private final String host;
	private final int port;
	private final boolean tls;
	private final Queue<ChatEvent> events = new ConcurrentLinkedQueue<>();
	private volatile boolean running = true;
	private volatile boolean joined;
	private volatile Socket socket;
	private Thread thread;

	public TwitchClient(String channel) {
		this(channel, HOST, TLS_PORT, true);
	}

	/** For tests: plain TCP to a local fake server. */
	public TwitchClient(String channel, String host, int port, boolean tls) {
		this.channel = channel.toLowerCase(Locale.ROOT).replace("#", "").trim();
		this.host = host;
		this.port = port;
		this.tls = tls;
	}

	public static boolean validChannel(String name) {
		return name != null && name.replace("#", "").matches("[A-Za-z0-9_]{3,25}");
	}

	public void start() {
		thread = new Thread(this, "ChatChaos Twitch #" + channel);
		thread.setDaemon(true);
		thread.start();
	}

	public void stop() {
		running = false;
		Socket s = socket;
		if (s != null) {
			try {
				s.close();
			} catch (IOException ignored) {
				// closing anyway
			}
		}
		if (thread != null) thread.interrupt();
	}

	public String channel() {
		return channel;
	}

	public boolean joined() {
		return joined;
	}

	/** Next event for the server thread, or null. */
	public ChatEvent poll() {
		return events.poll();
	}

	@Override
	public void run() {
		long backoff = 1000;
		while (running) {
			try {
				session();
				backoff = 1000;
			} catch (IOException e) {
				if (!running) break;
				ChatChaos.LOGGER.warn("Chat Chaos: Twitch connection lost ({}), retrying in {} s", e.getMessage(), backoff / 1000);
			}
			joined = false;
			if (!running) break;
			try {
				Thread.sleep(backoff);
			} catch (InterruptedException e) {
				break;
			}
			backoff = Math.min(backoff * 2, 60_000);
		}
	}

	private void session() throws IOException {
		// Plain TCP is only for the local fake server in tests; the public constructor always uses TLS.
		Socket s = tls ? SSLSocketFactory.getDefault().createSocket() : new Socket(); // nosemgrep: java.lang.security.audit.crypto.unencrypted-socket.unencrypted-socket
		socket = s;
		try (s) {
			s.connect(new InetSocketAddress(host, port), 10_000);
			s.setSoTimeout(6 * 60_000); // Twitch pings about every 5 minutes
			OutputStream out = s.getOutputStream();
			BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
			send(out, "CAP REQ :twitch.tv/tags twitch.tv/commands");
			send(out, "PASS SCHMOOPIIE");
			send(out, "NICK justinfan" + ThreadLocalRandom.current().nextInt(10000, 99999));
			send(out, "JOIN #" + channel);
			String line;
			while (running && (line = in.readLine()) != null) {
				ChatEvent e = IrcParser.parse(line);
				if (e == null) continue;
				if (e instanceof ChatEvent.Ping p) {
					send(out, "PONG :" + p.payload());
				} else if (e instanceof ChatEvent.Reconnect) {
					return;
				} else {
					if (e instanceof ChatEvent.Joined) {
						joined = true;
					}
					if (events.size() < MAX_QUEUE) events.add(e);
				}
			}
		}
	}

	private static void send(OutputStream out, String line) throws IOException {
		out.write((line + "\r\n").getBytes(StandardCharsets.UTF_8));
		out.flush();
	}
}
