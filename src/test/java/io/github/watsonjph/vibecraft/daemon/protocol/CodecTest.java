package io.github.watsonjph.vibecraft.daemon.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class CodecTest {
	static Message[] everyMessage() {
		JsonObject data = JsonParser.parseString("{\"text\":\"line one\\nline two \u00e9 <b>\",\"n\":3}").getAsJsonObject();
		return new Message[] {
				new Message.Hello("secret", 1, Map.of("g1", 42L)),
				new Message.Welcome(1, "0.1.0"),
				new Message.Cmd("c1", "run.start", data, new Message.Actor("uuid", "Steve")),
				new Message.Reply("c1", true, null, new JsonPrimitive("ok")),
				new Message.Reply("c1", false, "no such goal", null),
				new Message.Event("g1", 7, 1700000000000L, "agent.edit", "t1", "a1", data),
				new Message.Event("g1", 8, 1700000000000L, "goal.created", null, null, data),
				new Message.ReplayDone("g1", 8),
		};
	}

	@ParameterizedTest
	@MethodSource("everyMessage")
	void roundTripsOnOneLine(Message message) {
		String line = Codec.encode(message);

		assertFalse(line.contains("\n"));
		assertEquals(message, Codec.decode(line));
	}

	@Test
	void usesTheDocumentedFieldNames() {
		String line = Codec.encode(new Message.ReplayDone("g1", 8));

		assertEquals("{\"t\":\"replay.done\",\"goal\":\"g1\",\"seq\":8}", line);
	}

	@Test
	void ignoresUnknownFields() {
		assertEquals(new Message.Welcome(1, "9.0"),
				Codec.decode("{\"t\":\"welcome\",\"protocol\":1,\"daemonVersion\":\"9.0\",\"new\":[1]}"));
	}

	@Test
	void keepsUnknownEventTypesWithTheirData() {
		Message.Event event = assertInstanceOf(Message.Event.class, Codec.decode(
				"{\"t\":\"event\",\"goal\":\"g\",\"seq\":1,\"ts\":2,\"type\":\"agent.dance\",\"data\":{\"style\":\"tango\"}}"));

		assertEquals("agent.dance", event.type());
		assertEquals("tango", event.data().get("style").getAsString());
	}

	@Test
	void keepsUnknownMessageTypesWhole() {
		String line = "{\"t\":\"hologram\",\"x\":1}";

		assertEquals(line, Codec.encode(assertInstanceOf(Message.Unknown.class, Codec.decode(line))));
	}

	@ParameterizedTest
	@ValueSource(strings = {"", "nonsense", "[]", "{}", "{\"t\":5", "{\"t\":\"hello\",\"protocol\":1}",
			"{\"t\":\"event\",\"goal\":\"g\",\"seq\":0,\"type\":\"x\",\"data\":{}}"})
	void rejectsLinesThatAreNotMessages(String line) {
		assertThrows(JsonParseException.class, () -> Codec.decode(line));
	}

	@Test
	void neverRevealsTheToken() {
		Exception error = assertThrows(JsonParseException.class,
				() -> Codec.decode("{\"t\":\"hello\",\"token\":\"secret\",\"protocol\":1,\"cursors\":{\"g\":null}}"));

		for (Throwable e = error; e != null; e = e.getCause()) assertFalse(e.toString().contains("secret"));
		assertFalse(new Message.Hello("secret", 1, Map.of()).toString().contains("secret"));
	}
}
