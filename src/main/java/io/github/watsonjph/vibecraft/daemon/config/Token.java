package io.github.watsonjph.vibecraft.daemon.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;

/** The secret a client must send before the daemon talks to it. */
public final class Token {
	private Token() {
	}

	/** Call while holding the daemon lock: two processes creating it at once would disagree. */
	public static String loadOrCreate(Path file) throws IOException {
		if (Files.exists(file)) {
			String token = Files.readString(file).strip();
			if (token.matches("[0-9a-f]{64}")) return token;
			throw new IOException(file + " is damaged; delete it and a new one will be created");
		}
		byte[] bytes = new byte[32];
		new SecureRandom().nextBytes(bytes);
		String token = HexFormat.of().formatHex(bytes);

		Files.createDirectories(file.getParent());
		Path temp = file.resolveSibling(file.getFileName() + ".tmp");
		Files.deleteIfExists(temp);
		// Created restricted, not restricted afterwards, so there is no window in which others can open it.
		Files.createFile(temp, ownerOnly(file));
		if (!isOwnerOnly(temp)) {
			Files.delete(temp);
			throw new IOException(file + " cannot be restricted to its owner on this drive;"
					+ " move the state directory to one that supports file permissions");
		}
		Files.writeString(temp, token);
		Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE);
		return token;
	}

	/** Some drives (FAT, WSL and network mounts) accept the restriction and silently ignore it. */
	private static boolean isOwnerOnly(Path file) throws IOException {
		if (file.getFileSystem().supportedFileAttributeViews().contains("posix")) {
			return PosixFilePermissions.toString(Files.getPosixFilePermissions(file)).equals("rw-------");
		}
		return Files.getFileStore(file).supportsFileAttributeView("acl");
	}

	private static FileAttribute<?>[] ownerOnly(Path file) throws IOException {
		Set<String> views = file.getFileSystem().supportedFileAttributeViews();
		if (views.contains("posix")) {
			return new FileAttribute<?>[] {
					PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------"))};
		}
		if (views.contains("acl")) {
			List<AclEntry> acl = List.of(AclEntry.newBuilder()
					.setType(AclEntryType.ALLOW)
					.setPrincipal(file.getFileSystem().getUserPrincipalLookupService()
							.lookupPrincipalByName(System.getProperty("user.name")))
					.setPermissions(EnumSet.allOf(AclEntryPermission.class))
					.build());
			return new FileAttribute<?>[] {new FileAttribute<List<AclEntry>>() {
				@Override
				public String name() {
					return "acl:acl";
				}

				@Override
				public List<AclEntry> value() {
					return acl;
				}
			}};
		}
		return new FileAttribute<?>[0];
	}
}
