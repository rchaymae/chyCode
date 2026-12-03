package com.chycode.workspace;

import com.github.difflib.DiffUtils;
import com.github.difflib.patch.AbstractDelta;
import com.github.difflib.patch.Patch;
import java.util.List;
import org.springframework.stereotype.Service;

/** Line diffs between a file's current content and a proposed one. */
@Service
public class DiffService {

    public record DiffStats(int added, int removed) {
        @Override
        public String toString() {
            return "+" + added + " -" + removed;
        }
    }

    public DiffStats stats(String before, String after) {
        int added = 0;
        int removed = 0;
        for (AbstractDelta<String> delta : patch(before, after).getDeltas()) {
            added += delta.getTarget().size();
            removed += delta.getSource().size();
        }
        return new DiffStats(added, removed);
    }

    private static Patch<String> patch(String before, String after) {
        return DiffUtils.diff(lines(before), lines(after));
    }

    private static List<String> lines(String text) {
        return text == null || text.isEmpty() ? List.of() : text.lines().toList();
    }
}
