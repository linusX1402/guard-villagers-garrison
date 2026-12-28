package io.github.linusx1402.garrison.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import org.junit.jupiter.api.Test;

/** The shipped street templates of tools/structures/GenStreets.java: a 3 wide path and a 14 deep lot beside it. */
class StreetTemplateTest {
	@Test
	void streets_are_17_wide() throws IOException {
		for (String style : List.of("plains", "desert", "savanna", "taiga", "snowy")) {
			for (String street : VillagePieces.STREETS) {
				String path = "/data/guardvillagersgarrison/structure/village/" + style + "/streets/" + street + ".nbt";
				try (InputStream in = StreetTemplateTest.class.getResourceAsStream(path)) {
					assertNotNull(in, path);
					CompoundTag root = NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
					ListTag size = root.getListOrEmpty("size");
					assertEquals(17, size.getIntOr(0, 0), path);
				}
			}
		}
	}
}
