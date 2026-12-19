package dev.biosplice.client.compat;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import dev.biosplice.client.screen.BioSpliceConfigScreen;

public final class BioSpliceModMenuApi implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return BioSpliceConfigScreen::new;
    }
}
