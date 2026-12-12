package com.mixtervee.irstudio;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Additive import: preserve existing commands and skip exact portable duplicates. */
final class BatchRemoteImport {
    final List<IrplusCodec.Remote> added = new ArrayList<>();
    int duplicates, overLimit;
    private final Set<String> seen = new HashSet<>();
    private final int existingCount;

    BatchRemoteImport(List<IrplusCodec.Remote> existing) {
        existingCount = existing.size();
        for (IrplusCodec.Remote remote : existing) seen.add(IrplusCodec.write(remote));
    }

    void add(List<IrplusCodec.Remote> remotes) {
        for (IrplusCodec.Remote remote : remotes) {
            String key = IrplusCodec.write(remote);
            if (seen.contains(key)) { duplicates++; continue; }
            if (existingCount + added.size() >= 100) { overLimit++; continue; }
            seen.add(key);
            added.add(remote);
        }
    }
}
