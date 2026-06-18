package com.evolutionmod.client;

import com.evolutionmod.core.EvolutionCapability;
import com.evolutionmod.genetics.Gene;
import com.evolutionmod.genetics.Genome;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.entity.LivingEntity;

import java.awt.*;

/**
 * Couche de rendu client qui applique les mutations génétiques visuellement.
 *
 * Applique :
 *  - Teinte colorée HSV selon COLOR_HUE / SATURATION / BRIGHTNESS
 *  - Overlay bioluminescent (pulsant) si BIOLUMINESCENCE > 4
 *  - Overlay épineux si SKIN_TEXTURE ≈ 2
 *  - Pulsation lumineuse si très bioluminescent
 *
 * S'attache à n'importe quel EntityRenderer via RenderLayer.
 */
public class GeneticEntityRenderer<T extends LivingEntity, M extends EntityModel<T>>
        extends RenderLayer<T, M> {

    // Fréquence de pulsation bioluminescente (ticks)
    private static final float PULSE_FREQ = 0.08f;

    public GeneticEntityRenderer(RenderLayerParent<T, M> parent) {
        super(parent);
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource bufferSource,
                       int packedLight, T entity,
                       float limbSwing, float limbSwingAmount,
                       float partialTick, float ageInTicks,
                       float netHeadYaw, float headPitch) {

        EvolutionCapability.getEvolutionData(entity).ifPresent(evoData -> {
            Genome genome = evoData.getGenome();
            if (genome == null) return;

            // ── Couleur génétique ──────────────────────────────────────
            float hue  = (float)(genome.getGeneValue(Gene.GeneType.COLOR_HUE) / 360.0);
            float sat  = (float) genome.getGeneValue(Gene.GeneType.COLOR_SATURATION);
            float bri  = (float) Math.max(0.35, genome.getGeneValue(Gene.GeneType.COLOR_BRIGHTNESS));

            int rgb = Color.HSBtoRGB(hue, Math.min(1f, sat), Math.min(1f, bri));
            float r = ((rgb >> 16) & 0xFF) / 255f;
            float g = ((rgb >>  8) & 0xFF) / 255f;
            float b = ( rgb        & 0xFF) / 255f;

            // Seulement si la couleur est significativement différente du blanc
            if (sat > 0.15f) {
                renderColorOverlay(poseStack, bufferSource, packedLight, entity,
                        r, g, b, 0.35f);
            }

            // ── Bioluminescence ────────────────────────────────────────
            double biolum = genome.getGeneValue(Gene.GeneType.BIOLUMINESCENCE);
            if (biolum > 4.0) {
                // Pulsation sinusoïdale
                float pulse = (float)(0.5 + 0.5 * Math.sin(ageInTicks * PULSE_FREQ));
                float alpha = 0.15f + 0.25f * pulse * (float)(biolum / 15.0);

                // Teinte bleutée-verdâtre pour la bioluminescence
                renderColorOverlay(poseStack, bufferSource, 15728880 /* full bright */,
                        entity, 0.1f + 0.4f * pulse, 0.9f, 0.6f + 0.3f * pulse, alpha);
            }

            // ── Texture épineuse (SKIN_TEXTURE ≈ 2) ───────────────────
            double skinTex = genome.getGeneValue(Gene.GeneType.SKIN_TEXTURE);
            if (skinTex > 1.5 && skinTex < 2.5) {
                renderSpinyOverlay(poseStack, bufferSource, packedLight, entity);
            }

            // ── Texture écailleuse (SKIN_TEXTURE ≈ 1) ─────────────────
            if (skinTex > 0.5 && skinTex < 1.5) {
                renderScalyOverlay(poseStack, bufferSource, packedLight, entity);
            }
        });
    }

    // ──────────────────────────────────────────────────────────────────────
    //  Helpers de rendu
    // ──────────────────────────────────────────────────────────────────────

    /**
     * Overlay coloré semi-transparent sur le modèle existant.
     * Utilise TRANSLUCENT pour ne pas casser les textures d'origine.
     */
    private void renderColorOverlay(PoseStack poseStack, MultiBufferSource bufferSource,
                                    int light, T entity,
                                    float r, float g, float b, float a) {
        // On réutilise le même modèle parent avec un RenderType translucide
        M model = getParentModel();
        model.prepareMobModel(entity, 0, 0, 0);

        VertexConsumer vc = bufferSource.getBuffer(
                RenderType.entityTranslucentCull(
                        // Texture de l'entité parente (overlay par-dessus)
                        getParentModel().getClass().getSimpleName().equals("ZombieModel")
                                ? net.minecraft.resources.ResourceLocation.parse("textures/entity/zombie/zombie.png")
                                : net.minecraft.resources.ResourceLocation.parse("textures/misc/white.png")
                )
        );

        model.renderToBuffer(poseStack, vc, light, net.minecraft.client.renderer.LightTexture.FULL_BRIGHT,
                r, g, b, a);
    }

    /**
     * Overlay épineux — petits traits sombres simulant des épines.
     */
    private void renderSpinyOverlay(PoseStack poseStack, MultiBufferSource bufferSource,
                                    int light, T entity) {
        renderColorOverlay(poseStack, bufferSource, light, entity,
                0.15f, 0.08f, 0.05f, 0.25f);
    }

    /**
     * Overlay écailleux — teinte métallique légère.
     */
    private void renderScalyOverlay(PoseStack poseStack, MultiBufferSource bufferSource,
                                    int light, T entity) {
        renderColorOverlay(poseStack, bufferSource, light, entity,
                0.6f, 0.65f, 0.7f, 0.18f);
    }
}
