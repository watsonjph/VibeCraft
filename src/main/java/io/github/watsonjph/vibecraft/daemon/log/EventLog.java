package io.github.watsonjph.vibecraft.daemon.log;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import io.github.watsonjph.vibecraft.daemon.protocol.Codec;
import io.github.watsonjph.vibecraft.daemon.protocol.Message.Event;
import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;

/**
 * The append-only event log of one goal, one JSON line per event, numbered from 1.
 * Safe to use from several threads. Only one instance may have a file open.
 */
public final class EventLog implements AutoCloseable {
	private static final int TAIL_CHUNK = 8192;
	/** How {@link Codec} starts every event, so a torn only line can be told from another file. */
	private static final String LINE_START = "{\"t\":\"event\",";

	private final String goal;
	private final Path path;
	// Not a FileChannel: interrupting a thread inside one closes it for every other thread.
	private final RandomAccessFile file;
	private long end;
	private long lastSeq;

	private EventLog(String goal, Path path, RandomAccessFile file) {
		this.goal = goal;
		this.path = path;
		this.file = file;
	}

	/** An unfinished last line, left by a crash, is removed. */
	public static EventLog open(String goal, Path path) throws IOException {
		Files.createDirectories(path.getParent());
		EventLog log = new EventLog(goal, path, new RandomAccessFile(path.toFile(), "rw"));
		try {
			log.recover();
			return log;
		} catch (IOException | RuntimeException e) {
			log.close();
			throw e;
		}
	}

	/**
	 * Hands the event to the operating system before returning, so it survives this process
	 * crashing. It is not forced to disk, so a power cut can lose the newest events.
	 *
	 * @param task may be null
	 * @param agent may be null
	 */
	public synchronized Event append(String type, String task, String agent, JsonObject data) throws IOException {
		Event event = new Event(goal, lastSeq + 1, System.currentTimeMillis(), type, task, agent, data);
		byte[] line = (Codec.encode(event) + "\n").getBytes(StandardCharsets.UTF_8);
		// Seeking to the known end overwrites whatever a failed write (disk full) left behind.
		file.seek(end);
		file.write(line);
		end += line.length;
		lastSeq = event.seq();
		return event;
	}

	/** Passes on, in order, every event after {@code afterSeq} that was logged before this call. */
	public void replay(long afterSeq, Consumer<Event> consumer) throws IOException {
		long upTo = lastSeq();
		if (afterSeq >= upTo) return;
		// shortcut: reads from the start of the file, add an index if long goals replay slowly
		try (BufferedReader reader = new BufferedReader(
				new InputStreamReader(new FileInputStream(path.toFile()), StandardCharsets.UTF_8))) {
			long seq = 0;
			while (seq < upTo) {
				Event event = parse(reader.readLine());
				seq = event.seq();
				if (seq > afterSeq) consumer.accept(event);
			}
		}
	}

	public synchronized long lastSeq() {
		return lastSeq;
	}

	@Override
	public synchronized void close() throws IOException {
		file.close();
	}

	private void recover() throws IOException {
		end = afterLastNewline(file.length());
		if (end == 0) {
			String head = read(0, Math.min(file.length(), LINE_START.length()));
			if (!LINE_START.startsWith(head)) throw notAnEvent();
		} else {
			long start = afterLastNewline(end - 1);
			lastSeq = parse(read(start, end - 1 - start)).seq();
		}
		// Only now that the file is known to be an event log: this destroys what it cuts off.
		file.setLength(end);
	}

	private String read(long start, long length) throws IOException {
		byte[] bytes = new byte[Math.toIntExact(length)];
		file.seek(start);
		file.readFully(bytes);
		return new String(bytes, StandardCharsets.UTF_8);
	}

	private long afterLastNewline(long length) throws IOException {
		byte[] chunk = new byte[TAIL_CHUNK];
		while (length > 0) {
			int size = (int) Math.min(chunk.length, length);
			file.seek(length - size);
			file.readFully(chunk, 0, size);
			for (int i = size - 1; i >= 0; i--) {
				if (chunk[i] == '\n') return length - size + i + 1;
			}
			length -= size;
		}
		return 0;
	}

	private Event parse(String line) throws IOException {
		try {
			if (line != null && Codec.decode(line) instanceof Event event) return event;
		} catch (JsonParseException e) {
			// reported below
		}
		throw notAnEvent();
	}

	private IOException notAnEvent() {
		return new IOException(path + " contains a line that is not an event");
	}
}
