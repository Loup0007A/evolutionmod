package com.evolutionmod.network;

import com.evolutionmod.EvolutionMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * Canal réseau pour synchroniser les données génétiques client/serveur.
 * Permet au client de connaître les gènes des entités pour les afficher correctement.
 */
public class EvolutionNetwork {

    private static final String PROTOCOL_VERSION = "1";

    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
        new ResourceLocation(EvolutionMod.MOD_ID, "evolution_sync"),
        () -> PROTOCOL_VERSION,
        PROTOCOL_VERSION::equals,
        PROTOCOL_VERSION::equals
    );

    private static int packetId = 0;

    public static void register() {
        CHANNEL.registerMessage(
            packetId++,
            SyncGenomePacket.class,
            SyncGenomePacket::encode,
            SyncGenomePacket::decode,
            SyncGenomePacket::handle
        );

        CHANNEL.registerMessage(
            packetId++,
            EvolutionEventPacket.class,
            EvolutionEventPacket::encode,
            EvolutionEventPacket::decode,
            EvolutionEventPacket::handle
        );

        EvolutionMod.LOGGER.info("Réseau d'évolution enregistré ({} packets)", packetId);
    }
}
