/*
 * Copyright 2026 fsoaidev
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.omg.sysml.interactive.SysMLInteractive;
import org.omg.sysml.interactive.SysMLInteractiveResult;

/**
 * Checks the SysML v2 model with the pilot implementation. Run by {@code check-model.sh}.
 */
final class CheckModel {

    /** Not used: this class has only static methods. */
    private CheckModel() {
    }

    /**
     * Loads the files one after the other, and stops with status 1 if one has an error or a warning.
     *
     * @param arguments folder of the SysML library, then the files, each one after those it uses
     * @throws IOException if a file cannot be read
     */
    public static void main(String[] arguments) throws IOException {
        SysMLInteractive checker = SysMLInteractive.getInstance();
        checker.loadLibrary(arguments[0]);
        int faults = 0;
        for (String name : List.of(arguments).subList(1, arguments.length)) {
            SysMLInteractiveResult result = checker.process(Files.readString(Path.of(name)));
            if (result.getException() != null) {
                faults++;
                System.out.println("FAULT " + name + System.lineSeparator() + result.formatException());
            } else if (!result.getIssues().isEmpty()) {
                faults++;
                // The tool numbers the files instead of naming them.
                System.out.println("FAULT " + name + System.lineSeparator() + result.formatIssues());
            } else {
                System.out.println("OK    " + name);
            }
        }
        System.exit(faults == 0 ? 0 : 1);
    }
}
