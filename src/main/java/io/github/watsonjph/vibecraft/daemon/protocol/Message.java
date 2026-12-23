package io.github.watsonjph.vibecraft.daemon.protocol;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.Map;
import java.util.Objects;

/** One line of the wire protocol described in docs/plan/modules.md. */
public sealed interface Message {
	int PROTOCOL_VERSION = 1;

	/** @param cursors goal id to the last sequence number the client has seen */
	record Hello(String token, int protocol, Map<String, Long> cursors) implements Message {
		public Hello {
			Objects.requireNonNull(token);
			cursors = cursors == null ? Map.of() : Map.copyOf(cursors);
		}

		@Override
		public String toString() {
			return "Hello[token=<redacted>, protocol=" + protocol + ", cursors=" + cursors + "]";
		}
	}

	record Welcome(int protocol, String daemonVersion) implements Message {
		public Welcome {
			Objects.requireNonNull(daemonVersion);
		}
	}

	record Actor(String uuid, String name) {
		public Actor {
			Objects.requireNonNull(uuid);
			Objects.requireNonNull(name);
		}
	}

	record Cmd(String id, String name, JsonObject args, Actor actor) implements Message {
		public Cmd {
			Objects.requireNonNull(id);
			Objects.requireNonNull(name);
			Objects.requireNonNull(args);
			Objects.requireNonNull(actor);
		}
	}

	/** {@code error} and {@code data} may be null. */
	record Reply(String id, boolean ok, String error, JsonElement data) implements Message {
		public Reply {
			Objects.requireNonNull(id);
		}
	}

	/**
	 * One event log entry. {@code type} stays a string so a type this version does not know is
	 * kept as it is. {@code ts} is epoch milliseconds. {@code task} and {@code agent} may be null.
	 */
	record Event(String goal, long seq, long ts, String type, String task, String agent, JsonObject data)
			implements Message {
		public Event {
			Objects.requireNonNull(goal);
			Objects.requireNonNull(type);
			Objects.requireNonNull(data);
			if (seq < 1) throw new IllegalArgumentException("seq starts at 1");
		}
	}

	record ReplayDone(String goal, long seq) implements Message {
		public ReplayDone {
			Objects.requireNonNull(goal);
		}
	}

	/** A message type from a newer version, kept whole. */
	record Unknown(String t, JsonObject raw) implements Message {
	}
}
