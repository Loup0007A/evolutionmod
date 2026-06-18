package com.evolutionmod.items;

import com.evolutionmod.core.EvolutionCapability;
import com.evolutionmod.genetics.Gene;
import com.evolutionmod.genetics.Genome;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

/**
 * Cristal Génomique — artefact central du mod.
 *
 * Usages :
 *  [CLIC DROIT sur mob]  → Séquencer : lire le génome du mob dans le cristal
 *  [CLIC DROIT + SHIFT]  → Injecter : transférer les gènes du cristal vers un mob
 *  [CLIC DROIT dans l'air] → Afficher le résumé du génome stocké
 *
 * Tiers selon les mutations stockées :
 *   0-10  mut  → Cristal Brut (violet pâle)
 *   11-30 mut  → Cristal Évolué (violet vif)
 *   31-60 mut  → Cristal Muté (rouge-violet)
 *   60+   mut  → Cristal Apex (arc-en-ciel)
 */
public class GeneticCrystalItem extends Item {

    public GeneticCrystalItem() {
        super(new Item.Properties().stacksTo(1).fireResistant());
    }

    // ──────────────────────────────────────────────────────
    //  Interaction avec une entité vivante
    // ──────────────────────────────────────────────────────

    @Override
    public InteractionResult interactLivingEntity(ItemStack stack, Player player,
                                                   LivingEntity target, InteractionHand hand) {
        if (player.level().isClientSide()) return InteractionResult.SUCCESS;

        if (player.isShiftKeyDown()) {
            // SHIFT + clic → Injection de gènes
            return injectGenes(stack, player, target);
        } else {
            // Clic simple → Séquençage du génome
            return sequenceGenome(stack, player, target);
        }
    }

    /**
     * Lit le génome de l'entité cible et le stocke dans le cristal.
     */
    private InteractionResult sequenceGenome(ItemStack stack, Player player, LivingEntity target) {
        var result = new InteractionResult[]{ InteractionResult.FAIL };

        EvolutionCapability.getEvolutionData(target).ifPresent(evoData -> {
            Genome genome = evoData.getGenome();
            if (genome == null) {
                player.sendSystemMessage(Component.literal("§cCette entité n'a pas de génome détectable."));
                result[0] = InteractionResult.FAIL;
                return;
            }

            // Stocker le génome dans le cristal
            stack.getOrCreateTag().put("StoredGenome", genome.toNBT());
            stack.getOrCreateTag().putString("SourceEntity",
                    target.getType().getDescriptionId());
            stack.getOrCreateTag().putInt("SequencedMutations", genome.getTotalMutations());

            // Renommer le cristal selon la lignée
            String tier = getTierName(genome.getTotalMutations());
            stack.setHoverName(Component.literal(
                tier + " §f[" + genome.getSpeciesLineage().split(">")[
                    genome.getSpeciesLineage().split(">").length - 1
                ] + "]"
            ));

            player.sendSystemMessage(Component.literal(
                "§6[Séquençage] §eGénome de §f" + target.getType().getDescriptionId() +
                " §ecapturé ! §7(" + genome.getTotalMutations() + " mutations, lignée: " +
                genome.getSpeciesLineage() + ")"
            ));

            // Effet visuel : particules autour du mob
            spawnSequencingParticles(target);

            result[0] = InteractionResult.SUCCESS;
        });

        return result[0];
    }

    /**
     * Injecte les gènes stockés dans l'entité cible.
     * Crée un transfert horizontal de gènes (HGT) — phénomène réel en biologie !
     */
    private InteractionResult injectGenes(ItemStack stack, Player player, LivingEntity target) {
        if (!stack.hasTag() || !stack.getTag().contains("StoredGenome")) {
            player.sendSystemMessage(Component.literal("§cLe cristal est vide. Séquencez d'abord un génome."));
            return InteractionResult.FAIL;
        }

        Genome storedGenome = Genome.fromNBT(stack.getTag().getCompound("StoredGenome"));

        EvolutionCapability.getEvolutionData(target).ifPresent(evoData -> {
            Genome targetGenome = evoData.getGenome();
            if (targetGenome == null) return;

            // Transfert horizontal : on croise les génomes
            Genome hybridGenome = targetGenome.reproduceWith(storedGenome,
                    target.level().getDayTime() / 24000L);

            evoData.setGenome(hybridGenome);

            // Appliquer immédiatement les nouvelles mutations
            com.evolutionmod.core.EvolutionManager.getInstance()
                    .applyGenomeMutations(target, hybridGenome);

            player.sendSystemMessage(Component.literal(
                "§5[Injection] §dTransfert génétique horizontal appliqué ! " +
                "§7Nouvelle lignée: §f" + hybridGenome.getSpeciesLineage()
            ));

            // Effets visuels
            target.level().broadcastEntityEvent(target, (byte) 20); // Cœurs de particules
        });

        // Le cristal se vide à 50% de chance (usage consomme)
        if (Math.random() < 0.5) {
            stack.getTag().remove("StoredGenome");
            stack.resetHoverName();
            player.sendSystemMessage(Component.literal("§7Le cristal s'est vidé lors de l'injection."));
        }

        return InteractionResult.SUCCESS;
    }

    // ──────────────────────────────────────────────────────
    //  Tooltip / Affichage
    // ──────────────────────────────────────────────────────

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context,
                                 List<Component> tooltip, TooltipFlag flag) {
        if (!stack.hasTag() || !stack.getTag().contains("StoredGenome")) {
            tooltip.add(Component.literal("§7Vide — Clic droit sur un mob pour séquencer"));
            tooltip.add(Component.literal("§8Shift + Clic droit → Injecter le génome"));
            return;
        }

        Genome genome = Genome.fromNBT(stack.getTag().getCompound("StoredGenome"));
        String source = stack.getTag().getString("SourceEntity");

        tooltip.add(Component.literal("§7Source: §f" + source));
        tooltip.add(Component.literal("§7Lignée: §f" + genome.getSpeciesLineage()));
        tooltip.add(Component.literal("§7Mutations: §f" + genome.getTotalMutations()));
        tooltip.add(Component.literal("§7Génération: §f" + calcMaxGeneration(genome)));
        tooltip.add(Component.literal(""));
        tooltip.add(Component.literal("§eTOP 3 gènes exprimés:"));

        // Afficher les 3 gènes les plus divergents de leur valeur par défaut
        genome.getAllGenes().entrySet().stream()
            .sorted((a, b) -> Integer.compare(b.getValue().getGeneration(), a.getValue().getGeneration()))
            .limit(3)
            .forEach(entry -> tooltip.add(Component.literal(
                "  §6" + entry.getKey().name() + " §7= §f" +
                String.format("%.2f", entry.getValue().getValue()) +
                " §8(gen " + entry.getValue().getGeneration() + ")"
            )));

        tooltip.add(Component.literal(""));
        tooltip.add(Component.literal("§8Shift + Clic droit → Injecter dans un mob"));
    }

    // ──────────────────────────────────────────────────────
    //  Helpers
    // ──────────────────────────────────────────────────────

    private String getTierName(int mutations) {
        if (mutations >= 60) return "§5§l✦ Cristal Apex";
        if (mutations >= 31) return "§4§lCristal Muté";
        if (mutations >= 11) return "§d§lCristal Évolué";
        return "§9Cristal Brut";
    }

    private int calcMaxGeneration(Genome genome) {
        return genome.getAllGenes().values().stream()
                .mapToInt(com.evolutionmod.genetics.Gene::getGeneration)
                .max().orElse(0);
    }

    private void spawnSequencingParticles(LivingEntity entity) {
        if (entity.level() instanceof net.minecraft.server.level.ServerLevel serverLevel) {
            serverLevel.sendParticles(
                net.minecraft.core.particles.ParticleTypes.PORTAL,
                entity.getX(), entity.getY() + entity.getBbHeight() / 2, entity.getZ(),
                20, 0.5, 0.5, 0.5, 0.05
            );
        }
    }
}
