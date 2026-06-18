package com.evolutionmod.client;

import com.evolutionmod.EvolutionMod;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Enregistre la couche de rendu génétique sur TOUS les mobs vivants.
 * Appelé côté client uniquement (Dist.CLIENT).
 *
 * GeneticEntityRenderer est ajouté en couche supplémentaire :
 * la texture d'origine est conservée, on applique un overlay.
 */
@Mod.EventBusSubscriber(modid = EvolutionMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public class ClientSetup {

    @SubscribeEvent
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        // Appliquer le renderer génétique à tous les entity types enregistrés
        for (var entityType : event.getEntityTypes()) {
            try {
                var renderer = event.getRenderer(entityType);
                if (renderer instanceof LivingEntityRenderer livingRenderer) {
                    livingRenderer.addLayer(new GeneticEntityRenderer(livingRenderer));
                    EvolutionMod.LOGGER.debug("Couche génétique ajoutée à : {}", entityType.toShortString());
                }
            } catch (Exception e) {
                // Certains renderers ne supportent pas les layers — ignorer silencieusement
            }
        }

        EvolutionMod.LOGGER.info("Couches de rendu génétiques enregistrées sur tous les mobs.");
    }
}
