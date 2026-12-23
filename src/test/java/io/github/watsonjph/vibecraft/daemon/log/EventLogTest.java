package io.github.watsonjph.vibecraft.daemon.log;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.google.gson.JsonObject;
import io.github.watsonjph.vibecraft.daemon.protocol.Message.Event;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class EventLogTest {
	@TempDir
	Path dir;

	@Test
	void replaysFromTheStartAndFromTheMiddle() throws IOException {
		try (EventLog log = open("g1")) {
			List<Event> written = List.of(append(log, "one"), append(log, "two"), append(log, "three"));

			assertEquals(List.of(1L, 2L, 3L), written.stream().map(Event::seq).toList());
			assertEquals(written, replay(log, 0));
			assertEquals(written.subList(1, 3), replay(log, 1));
			assertEquals(List.of(), replay(log, 3));
		}
	}

	@Test
	void continuesNumberingAfterReopening() throws IOException {
		try (EventLog log = open("g1")) {
			append(log, "one");
			append(log, "\u00e9".repeat(20_000));
		}
		try (EventLog log = open("g1")) {
			assertEquals(3, append(log, "three").seq());
			assertEquals(3, replay(log, 0).size());
		}
	}

	@Test
	void dropsALineTornByACrash() throws IOException {
		List<Event> kept;
		try (EventLog log = open("g1")) {
			kept = new ArrayList<>(List.of(append(log, "one"), append(log, "two")));
		}
		byte[] torn = ("{\"t\":\"event\",\"goal\":\"g1\",\"seq\":3,\"data\":{\"text\":\"" + "x".repeat(20_000) + "\u00e9")
				.getBytes(StandardCharsets.UTF_8);
		Files.write(file("g1"), Arrays.copyOf(torn, torn.length - 1), StandardOpenOption.APPEND);

		try (EventLog log = open("g1")) {
			assertEquals(kept, replay(log, 0));
			kept.add(append(log, "three"));
			assertEquals(3, kept.getLast().seq());
			assertEquals(kept, replay(log, 0));
		}
	}

	@Test
	void dropsATornLineWhenItIsTheOnlyOne() throws IOException {
		Files.createDirectories(file("g1").getParent());
		Files.writeString(file("g1"), "{\"t\":\"ev");

		try (EventLog log = open("g1")) {
			assertEquals(1, append(log, "one").seq());
			assertEquals(1, replay(log, 0).size());
		}
	}

	@ParameterizedTest
	@ValueSource(strings = {"my notes\n", "my notes", "line one\nline two", "{\"t\":\"hello\""})
	void refusesAFileThatIsNotAnEventLogAndLeavesItAlone(String content) throws IOException {
		Files.createDirectories(file("g1").getParent());
		Files.writeString(file("g1"), content);

		assertThrows(IOException.class, () -> open("g1"));
		assertEquals(content, Files.readString(file("g1")));
	}

	@Test
	void goalsAreNumberedSeparately() throws IOException {
		try (EventLog first = open("g1"); EventLog second = open("g2")) {
			append(first, "one");
			append(first, "two");

			assertEquals(1, append(second, "one").seq());
			assertEquals(3, append(first, "three").seq());
		}
	}

	@Test
	void staysGaplessWithSeveralWritersAndAReader() throws Exception {
		int writers = 4;
		int each = 250;
		try (EventLog log = open("g1"); ExecutorService pool = Executors.newFixedThreadPool(writers)) {
			List<Future<?>> running = new ArrayList<>();
			for (int w = 0; w < writers; w++) {
				running.add(pool.submit((Callable<Void>) () -> {
					for (int i = 0; i < each; i++) append(log, "event " + i);
					return null;
				}));
			}
			while (!running.stream().allMatch(Future::isDone)) assertGapless(replay(log, 0));
			for (Future<?> writer : running) writer.get();

			List<Event> all = replay(log, 0);
			assertGapless(all);
			assertEquals(writers * each, all.size());
		}
	}

	private static void assertGapless(List<Event> events) {
		assertEquals(LongStream.rangeClosed(1, events.size()).boxed().toList(),
				events.stream().map(Event::seq).toList());
	}

	private EventLog open(String goal) throws IOException {
		return EventLog.open(goal, file(goal));
	}

	private Path file(String goal) {
		return dir.resolve(goal).resolve("events.jsonl");
	}

	private static Event append(EventLog log, String text) throws IOException {
		JsonObject data = new JsonObject();
		data.addProperty("text", text);
		return log.append("agent.message", "t1", null, data);
	}

	private static List<Event> replay(EventLog log, long afterSeq) throws IOException {
		List<Event> events = new ArrayList<>();
		log.replay(afterSeq, events::add);
		return events;
	}
}
