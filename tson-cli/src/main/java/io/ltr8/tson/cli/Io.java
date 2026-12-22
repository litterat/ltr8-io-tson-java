package io.ltr8.tson.cli;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;

/** Shared file reading for {@link ValidateCommand}/{@link CompileCommand} -- unchecked, matching this codebase's own read/parse-stack convention. */
final class Io {

    private Io() {
    }

    static String readFile(Path path) {
        try {
            return Files.readString(path);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Why a file could not be read, named. An {@link IOException} from the file system usually carries the
     * offending path as its whole message and the failure <i>kind</i> only in its type, so the message alone
     * would print the path twice and no reason.
     */
    static String reason(IOException e) {
        return switch (e) {
            case NoSuchFileException ignored -> "no such file";
            case AccessDeniedException ignored -> "permission denied";
            case FileSystemException fs when fs.getReason() != null -> fs.getReason();
            default -> e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        };
    }
}
