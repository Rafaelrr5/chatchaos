package io.github.rafaelrr5.chatchaos.dev;

import com.mojang.blaze3d.platform.NativeImage;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Dev-only scripted client run: a rehearsal vote with fake viewers, a win, and a cheer, with screenshots. */
public final class ChaosDev implements ClientModInitializer {
	public static final String OUT = System.getProperty("chatchaos.dev");
	public static final boolean ENABLED = OUT != null;
	static final Logger LOG = LoggerFactory.getLogger("chatchaos-dev");
	private static File outDir;
	private static boolean created;
	private static int t;
	/** Optional script: lines of "cmd <command>", "wait <ticks>", "shot <name>", "hud off|on", "fov <deg>", "fly". */
	private static final String SCRIPT = System.getProperty("chatchaos.devscript", "");
	private static java.util.List<String> steps;
	private static int stepIdx, waitLeft;

	@Override
	public void onInitializeClient() {
		if (!ENABLED) return;
		outDir = new File(OUT);
		outDir.mkdirs();
		ClientTickEvents.END_CLIENT_TICK.register(ChaosDev::tick);
	}

	private static void cmd(Minecraft mc, String c) {
		mc.player.connection.sendCommand(c);
	}

	private static void tick(Minecraft mc) {
		mc.options.pauseOnLostFocus = false;
		if (!created && (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen)) {
			created = true;
			GameRules rules = new GameRules();
			rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
			rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
			LevelSettings s = new LevelSettings("chaos-dev-" + System.currentTimeMillis(), GameType.CREATIVE, false,
					Difficulty.NORMAL, true, rules, WorldDataConfiguration.DEFAULT);
			mc.createWorldOpenFlows().createFreshLevel(s.levelName(), s, new WorldOptions(11L, false, false),
					ra -> ra.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
					mc.screen);
			return;
		}
		if (mc.player == null || mc.level == null) return;
		t++;
		if (!SCRIPT.isBlank()) {
			script(mc);
			return;
		}
		switch (t) {
			case 40 -> {
				for (String c : new String[] {"time set 1000", "weather clear", "fill -10 -61 -10 10 -61 30 minecraft:grass_block",
						"fill -4 -60 14 4 -60 14 minecraft:oak_leaves", "tp @s 0 -60 0 0 10", "chaos sim rehearse true"}) cmd(mc, c);
			}
			case 90 -> {
				String[][] votes = {{"ana", "2"}, {"bob", "2"}, {"cid", "1"}, {"dee", "2"}, {"eli", "3"}, {"fer", "1"}, {"gui", "2"}};
				for (String[] v : votes) cmd(mc, "chaos sim chat " + v[0] + " " + v[1]);
			}
			case 110 -> shot(mc, "1_vote_bossbar");
			case 120 -> cmd(mc, "chaos vote end");
			case 128 -> shot(mc, "2_winner_title");
			case 134 -> shot(mc, "2b_winner_title");
			case 200 -> cmd(mc, "chaos sim bits ana 500");
			case 210 -> shot(mc, "3_cheer_title");
			case 216 -> shot(mc, "3b_cheer_title");
			case 260 -> {
				LOG.info("DEV: done");
				mc.stop();
			}
			default -> {}
		}
	}

	private static void script(Minecraft mc) {
		try {
			if (steps == null) steps = java.nio.file.Files.readAllLines(java.nio.file.Path.of(SCRIPT));
		} catch (java.io.IOException e) {
			LOG.error("DEV: cannot read script", e);
			mc.stop();
			return;
		}
		if (t < 60) return;
		if (waitLeft > 0) { waitLeft--; return; }
		while (stepIdx < steps.size()) {
			String line = steps.get(stepIdx++).trim();
			if (line.isEmpty() || line.startsWith("#")) continue;
			String[] p = line.split(" ", 2);
			switch (p[0]) {
				case "cmd" -> cmd(mc, p[1]);
				case "wait" -> { waitLeft = Integer.parseInt(p[1]); return; }
				case "shot" -> { shot(mc, p[1]); waitLeft = 2; return; }
				case "hud" -> mc.options.hideGui = p[1].equals("off");
				case "fov" -> mc.options.fov().set(Integer.parseInt(p[1]));
				case "bright" -> mc.options.gamma().set(1.0);
				case "fly" -> { mc.player.getAbilities().flying = true; mc.player.onUpdateAbilities(); }
				default -> LOG.warn("DEV: unknown step {}", line);
			}
		}
		LOG.info("DEV: done");
		mc.stop();
	}

	public static void afterFrame() {}

	private static void shot(Minecraft mc, String name) {
		NativeImage img = Screenshot.takeScreenshot(mc.getMainRenderTarget());
		int w = img.getWidth(), h = img.getHeight();
		int[] px = new int[w * h];
		for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
			int abgr = img.getPixelRGBA(x, y);
			px[y * w + x] = (abgr & 0xFF00FF00) | ((abgr >> 16) & 0xFF) | ((abgr & 0xFF) << 16);
		}
		img.close();
		File out = new File(outDir, name + ".png");
		Util.ioPool().execute(() -> {
			try {
				BufferedImage bi = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
				bi.setRGB(0, 0, w, h, px, 0, w);
				ImageIO.write(bi, "png", out);
			} catch (Exception e) {
				LOG.error("shot {} failed", name, e);
			}
		});
		LOG.info("DEV: shot {}", name);
	}
}
