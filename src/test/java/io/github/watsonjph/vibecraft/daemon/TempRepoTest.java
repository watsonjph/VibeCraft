package io.github.watsonjph.vibecraft.daemon;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TempRepoTest {
	@Test
	void hasOneCommitAndItsOwnRoot(@TempDir Path dir) throws Exception {
		TempRepo repo = TempRepo.create(dir.resolve("repo with spaces"));

		assertEquals("1", repo.git("rev-list", "--count", "HEAD"));
		assertEquals("", repo.git("status", "--porcelain"));
		assertEquals(repo.dir().toRealPath(), Path.of(repo.git("rev-parse", "--show-toplevel")).toRealPath());
	}
}
