package net.manaz.vtp.prediction;

import net.manaz.vtp.VtpPersistence;
import net.manaz.vtp.render.VillagerTracker;
import net.manaz.vtp.seed.SeedProvider;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.npc.villager.VillagerData;
import net.minecraft.world.inventory.MerchantMenu;
import java.util.*;

import static net.manaz.vtp.VtpText.tr;

/** One transaction shared by commands and GUI. A stale or unrelated confirmation is rejected. */
public final class CalibrationService {
    private record Binding(long epoch, UUID uuid, VillagerData data, long seed, long revision) {}
    private static Binding binding;
    private static List<Integer> candidates = List.of();
    private CalibrationService() {}
    public static void clear() { binding = null; candidates = List.of(); }
    public static String problem(VillagerData data) {
        if (Minecraft.getInstance().getSingleplayerServer() != null) return tr("calibrate.singleplayer");
        if (!SeedProvider.hasSeed()) return tr("calibrate.no_seed");
        return PredictionEngine.compatibilityProblem(data.profession(), data.level());
    }
    public static List<Integer> search(UUID uuid, VillagerData data, List<PredictionEngine.CalibrationSpec> specs) {
        clear();
        if (uuid == null || !problem(data).isEmpty()) return List.of();
        binding = new Binding(VtpPersistence.epoch(), uuid, data, SeedProvider.getSeed().orElseThrow(), VillagerTracker.observationRevision(uuid));
        candidates = PredictionEngine.findCalibrationSequence(binding.seed(), data, specs);
        return candidates;
    }
    public static boolean confirm(UUID uuid, VillagerData data, int round) {
        if (binding == null || !binding.equals(new Binding(VtpPersistence.epoch(), uuid, data,
                SeedProvider.getSeed().orElse(0), VillagerTracker.observationRevision(uuid))) || !candidates.contains(round)) return false;
        PredictionEngine.applyCalibration(data.profession(), data.level(), round);
        VillagerTracker.resetAfterCalibrate(uuid, data, round);
        VtpPersistence.saveCurrentWorldState();
        clear();
        return true;
    }

    public record CheckResult(boolean calibrated, List<Integer> matches, String message) {}

    public static CheckResult checkObservations(UUID uuid, VillagerData data) {
        String problem = data == null || uuid == null ? tr("calibrate.look") : problem(data);
        CheckResult result;
        if (!problem.isEmpty()) result = new CheckResult(false, List.of(), problem);
        else {
            var matches = search(uuid, data, CalibrationListStore.toSpecs());
            if (matches.size() == 1) {
                boolean applied = confirm(uuid, data, matches.getFirst());
                result = new CheckResult(applied, List.of(), applied ? tr("calibrate.done") : tr("calibrate.changed"));
            } else result = new CheckResult(false, matches, matches.isEmpty()
                    ? tr("calibrate.no_match")
                    : tr("calibrate.matches", matches.size()) + " " + tr(data.level() == 1 ? "calibrate.another" : "calibrate.no_rerolls"));
        }
        CalibrationListStore.feedback(result.message());
        return result;
    }

    public static String captureProblem(MerchantMenu menu) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.player.containerMenu != menu) return tr("calibrate.open");
        UUID uuid = VillagerTracker.getMenuVillagerUuid();
        var data = VillagerTracker.getData(uuid).orElse(null);
        if (uuid == null || data == null) return tr("calibrate.waiting");
        String problem = problem(data);
        if (!problem.isEmpty()) return problem;
        if (PredictionEngine.alwaysOffersAll(data, data.level()))
{
            String profession = net.manaz.vtp.gui.VtpUi.profession(VillagerTracker.professionId(data.profession()));
            return tr("calibrate.fixed", profession.toLowerCase(Locale.ROOT), profession);
        }
        if (menu.getOffers().isEmpty() || VillagerTracker.getCalibrationOffers(uuid).isEmpty())
            return tr("calibrate.open_before");
        if (CalibrationListStore.hasCapture(VillagerTracker.observationRevision(uuid))) return tr("calibrate.recorded");
        if (CalibrationListStore.size() >= 100) return tr("calibrate.maximum");
        return "";
    }

    public static CheckResult capture(MerchantMenu menu) {
        String problem = captureProblem(menu);
        if (!problem.isEmpty()) return new CheckResult(false, List.of(), problem);
        UUID uuid = VillagerTracker.getMenuVillagerUuid();
        var data = VillagerTracker.getData(uuid).orElseThrow();
        VillagerTracker.updateAndSelect(uuid, data);
        CalibrationListStore.add(CalibrationListStore.Observation.captured(
                VillagerTracker.getCalibrationOffers(uuid).orElseThrow(), VillagerTracker.observationRevision(uuid)));
        return checkObservations(uuid, data);
    }
}
