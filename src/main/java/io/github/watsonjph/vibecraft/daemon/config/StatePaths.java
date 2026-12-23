package io.github.watsonjph.vibecraft.daemon.config;

import java.nio.file.Path;
import java.time.YearMonth;
import java.util.regex.Pattern;

/** Where everything lives in the state directory. The layout is in docs/plan/modules.md. */
public record StatePaths(Path root) {
	public static final String HOME_PROPERTY = "vibecraft.home";

	private static final Pattern ID = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_-]{0,63}");

	public static StatePaths resolve() {
		String override = System.getProperty(HOME_PROPERTY);
		Path root = override != null ? Path.of(override) : Path.of(System.getProperty("user.home"), ".vibecraft");
		return new StatePaths(root.toAbsolutePath());
	}

	public Path config() {
		return root.resolve("config.json");
	}

	public Path token() {
		return root.resolve("token");
	}

	public Path lock() {
		return root.resolve("daemon.lock");
	}

	public Path port() {
		return root.resolve("daemon.port");
	}

	public Path prices() {
		return root.resolve("prices.json");
	}

	public Path daemonLog() {
		return root.resolve("logs").resolve("daemon.log");
	}

	public Path agent(String agentId) {
		return root.resolve("agents").resolve(id(agentId) + ".json");
	}

	public Path usage(YearMonth month) {
		return root.resolve("usage").resolve(month + ".jsonl");
	}

	public Path project(String projectId) {
		return projectDir(projectId).resolve("project.json");
	}

	public Path events(String projectId, String goalId) {
		return goalDir(projectId, goalId).resolve("events.jsonl");
	}

	public Path plan(String projectId, String goalId) {
		return goalDir(projectId, goalId).resolve("plan.json");
	}

	public Path worktree(String projectId, String taskId) {
		return root.resolve("worktrees").resolve(id(projectId)).resolve(id(taskId));
	}

	private Path projectDir(String projectId) {
		return root.resolve("projects").resolve(id(projectId));
	}

	private Path goalDir(String projectId, String goalId) {
		return projectDir(projectId).resolve("goals").resolve(id(goalId));
	}

	/** Ids arrive over the socket, so one like "../x" must not leave the state directory. */
	private static String id(String id) {
		if (!ID.matcher(id).matches()) throw new IllegalArgumentException("invalid id: " + id);
		return id;
	}
}
