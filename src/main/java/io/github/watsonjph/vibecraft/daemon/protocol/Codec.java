package io.github.watsonjph.vibecraft.daemon.protocol;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

/** Turns a {@link Message} into one line of JSON and back. */
public final class Codec {
	private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

	private Codec() {
	}

	/** The line has no trailing newline and never contains one. */
	public static String encode(Message message) {
		String t = switch (message) {
			case Message.Hello m -> "hello";
			case Message.Welcome m -> "welcome";
			case Message.Cmd m -> "cmd";
			case Message.Reply m -> "reply";
			case Message.Event m -> "event";
			case Message.ReplayDone m -> "replay.done";
			case Message.Unknown m -> m.t();
		};
		JsonObject line = new JsonObject();
		line.addProperty("t", t);
		JsonObject fields = message instanceof Message.Unknown u ? u.raw() : GSON.toJsonTree(message).getAsJsonObject();
		fields.entrySet().forEach(e -> line.add(e.getKey(), e.getValue()));
		return GSON.toJson(line);
	}

	/** @throws JsonParseException if the line is not a valid message */
	public static Message decode(String line) {
		try {
			JsonObject json = JsonParser.parseString(line).getAsJsonObject();
			String t = json.get("t").getAsString();
			Class<? extends Message> type = switch (t) {
				case "hello" -> Message.Hello.class;
				case "welcome" -> Message.Welcome.class;
				case "cmd" -> Message.Cmd.class;
				case "reply" -> Message.Reply.class;
				case "event" -> Message.Event.class;
				case "replay.done" -> Message.ReplayDone.class;
				default -> null;
			};
			return type == null ? new Message.Unknown(t, json) : GSON.fromJson(json, type);
		} catch (RuntimeException e) {
			// No cause attached: Gson puts field values, including the token, in its messages.
			throw new JsonParseException("not a valid protocol message");
		}
	}
}
