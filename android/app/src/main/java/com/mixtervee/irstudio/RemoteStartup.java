package com.mixtervee.irstudio;

import java.util.List;
import java.util.Objects;

/** Cold-start selection, independent of Android UI and without transmitting IR. */
final class RemoteStartup {
    private RemoteStartup() {}

    static boolean playable(IrplusCodec.Remote remote) {
        for (IrplusCodec.Item item : remote.items) {
            if (!item.space && item.prontoHex != null && !item.prontoHex.isEmpty()) return true;
        }
        return false;
    }

    static int select(List<IrplusCodec.Remote> remotes, int index, String manufacturer, String model) {
        if (manufacturer != null && model != null) {
            if (index >= 0 && index < remotes.size() && matches(remotes.get(index), manufacturer, model)
                    && playable(remotes.get(index))) return index;
            for (int i = 0; i < remotes.size(); i++) {
                if (matches(remotes.get(i), manufacturer, model) && playable(remotes.get(i))) return i;
            }
        }
        for (int i = 0; i < remotes.size(); i++) if (playable(remotes.get(i))) return i;
        return -1;
    }

    private static boolean matches(IrplusCodec.Remote remote, String manufacturer, String model) {
        return Objects.equals(remote.manufacturer, manufacturer) && Objects.equals(remote.model, model);
    }
}
