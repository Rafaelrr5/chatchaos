package io.github.rafaelrr5.chatchaos.twitch;

/** Things that come in from stream chat. */
public sealed interface ChatEvent {
	/** A chat line. {@code bits} is above 0 for cheers. */
	record Message(String user, String text, int bits) implements ChatEvent {}

	/** A new sub or resub, or a single gifted sub ({@code gifter} non-null). */
	record Sub(String user, int months, String gifter) implements ChatEvent {}

	/** Someone gifted several subs at once. */
	record GiftBomb(String user, int count) implements ChatEvent {}

	record Raid(String user, int viewers) implements ChatEvent {}

	/** Protocol: the server wants a PONG with this payload. */
	record Ping(String payload) implements ChatEvent {}

	/** Protocol: Twitch asks the client to reconnect. */
	record Reconnect() implements ChatEvent {}

	/** Protocol: the channel was joined. */
	record Joined(String channel) implements ChatEvent {}
}
