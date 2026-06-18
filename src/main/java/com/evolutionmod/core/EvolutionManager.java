package com.evolutionmod.core;

import com.evolutionmod.EvolutionMod;
import com.evolutionmod.genetics.Gene;
import com.evolutionmod.genetics.GeneticEvent;
import com.evolutionmod.genetics.Genome;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.util.*;

/**
 * Le gestionnaire central de l'évolution.
 * Orchestre les cycles d'évolution quotidiens, gère les statistiques globales,
 * et coordonne les effets des mutations sur le monde.
 *
 * Chaque "jour Minecraft" = un cycle d'évolution.
 * Les entités évoluent, les arbres mutent, le monde change.
 */
public class EvolutionManager {

    private static EvolutionManager INSTANCE;

    // Statistiques globales d'évolution
    private long currentDay = 0;
    private long totalMutationsWorldwide = 0;
    private int speciationEvents = 0;
    private final Map<String, Integer> speciesPopulation = new HashMap<>();
    private final Map<String, List<GeneticEvent>> speciationHistory = new HashMap<>();

    // Pression environnementale actuelle (augmente avec le temps)
    private double globalEnvironmentalPressure = 0.1;

    // Cache des génomes globaux pour partager les mutations entre individus de même espèce
    private final Map<String, Genome> speciesTemplates = new HashMap<>();

    // =================== SINGLETON ===================

    public static EvolutionManager getInstance() {
        if (INSTANCE == null) {
            INSTANCE = new EvolutionManager();
        }
        return INSTANCE;
    }

    // =================== CYCLE JOURNALIER ===================

    /**
     * Appelé une fois par jour Minecraft (au changement de jour).
     * C'est le point central de tout le système évolutif.
     */
    public void onDayChange(long newDay, ServerLevel level) {
        this.currentDay = newDay;

        // La pression environnementale augmente progressivement
        // (le monde devient de plus en plus "hostile" aux formes de vie statiques)
        globalEnvironmentalPressure = Math.min(1.0, 0.05 + (newDay / 1000.0) * 0.95);

        EvolutionMod.LOGGER.info("=== CYCLE D'ÉVOLUTION - Jour {} === (pression: {:.2f})",
            newDay, globalEnvironmentalPressure);

        // Évoluer toutes les entités vivantes dans tous les mondes chargés
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server != null) {
            for (ServerLevel serverLevel : server.getAllLevels()) {
                evolveLevel(serverLevel, newDay);
            }
        }

        // Évoluer les arbres et plantes
        evolveTrees(level, newDay);

        logEvolutionStatus();
    }

    /**
     * Évolue toutes les entités d'un niveau.
     */
    private void evolveLevel(ServerLevel level, long day) {
        List<LivingEntity> entities = new ArrayList<>(
            level.getEntitiesOfClass(LivingEntity.class, 
                level.getWorldBorder().createBoundingBox(0))
        );

        int evolved = 0;
        for (LivingEntity entity : entities) {
            if (entity instanceof Player) continue; // Les joueurs n'évoluent pas (pour l'instant!)

            EvolutionCapability.getEvolutionData(entity).ifPresent(evoData -> {
                if (!evoData.hasEvolvedToday(day)) {
                    Genome genome = evoData.getGenome();
                    if (genome != null) {
                        Genome.EnvironmentData env = buildEnvironmentData(entity);
                        List<GeneticEvent> events = genome.applyDailyMutation(
                            globalEnvironmentalPressure, day
                        );

                        // Appliquer les mutations aux attributs réels de l'entité
                        applyGenomeMutations(entity, genome);

                        evoData.setLastEvolutionDay(day);
                        totalMutationsWorldwide += events.size();

                        // Détecter les speciations
                        for (GeneticEvent event : events) {
                            if (event.type == GeneticEvent.EventType.SPECIATION) {
                                speciationEvents++;
                                announceSpeciation(entity, genome.getSpeciesLineage(), level);
                            }
                        }
                    }
                }
            });
        }

        EvolutionMod.LOGGER.debug("Évolution de {} entités dans {}", entities.size(), level.dimension().location());
    }

    /**
     * Applique les valeurs génomiques aux attributs Minecraft réels de l'entité.
     * C'est ici que la génétique devient réalité dans le jeu.
     */
    public void applyGenomeMutations(LivingEntity entity, Genome genome) {
        try {
            // TAILLE DU CORPS
            double bodySize = genome.getGeneValue(Gene.GeneType.BODY_SIZE);
            if (bodySize > 0.1) {
                // Modifier l'échelle via NBT ou attributs
                entity.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH)
                    .setBaseValue(Math.max(1.0, genome.getGeneValue(Gene.GeneType.HEALTH_MAX)));
            }

            // VITESSE
            double speed = genome.getGeneValue(Gene.GeneType.SPEED);
            var speedAttr = entity.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
            if (speedAttr != null) {
                speedAttr.setBaseValue(Math.max(0.01, Math.min(1.0, speed * 0.1)));
            }

            // FORCE D'ATTAQUE
            double strength = genome.getGeneValue(Gene.GeneType.STRENGTH);
            var attackAttr = entity.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE);
            if (attackAttr != null) {
                attackAttr.setBaseValue(Math.max(0.5, strength));
            }

            // KNOCKBACK
            double defense = genome.getGeneValue(Gene.GeneType.DEFENSE);
            var knockback = entity.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE);
            if (knockback != null) {
                knockback.setBaseValue(Math.min(1.0, defense));
            }

            // BIOLUMINESCENCE -> effet lumineux
            double biolum = genome.getGeneValue(Gene.GeneType.BIOLUMINESCENCE);
            if (biolum > 5.0) {
                entity.setGlowingTag(true);
            }

            // VENIN -> application de l'effet potion lors des attaques
            // (géré dans EntityEvolutionHandler)

        } catch (Exception e) {
            EvolutionMod.LOGGER.warn("Erreur lors de l'application des mutations à {}: {}",
                entity.getType().getDescriptionId(), e.getMessage());
        }
    }

    /**
     * Fait évoluer les arbres et plantes du monde.
     * Les arbres accumulent des mutations dans leurs données de bloc.
     */
    private void evolveTrees(ServerLevel level, long day) {
        // L'évolution des arbres est gérée différemment :
        // On maintient des "génomes d'espèce" globaux par biome
        // qui dérivent lentement et affectent tous les nouveaux arbres générés.

        String[] treeSpecies = {"oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry"};

        for (String species : treeSpecies) {
            if (!speciesTemplates.containsKey(species)) {
                speciesTemplates.put(species, Genome.createForSpecies(species));
            }

            Genome treeGenome = speciesTemplates.get(species);
            List<GeneticEvent> events = treeGenome.applyDailyMutation(
                globalEnvironmentalPressure * 0.5, day // Les arbres évoluent plus lentement
            );

            if (!events.isEmpty()) {
                EvolutionMod.LOGGER.debug("Arbre {} a mutué : {} changement(s)", species, events.size());
            }
        }
    }

    /**
     * Construit les données environnementales pour une entité selon sa position.
     */
    private Genome.EnvironmentData buildEnvironmentData(LivingEntity entity) {
        Level level = entity.level();
        float temperature = level.getBiome(entity.blockPosition()).value()
            .getBaseTemperature();
        float humidity = level.getBiome(entity.blockPosition()).value()
            .getDownfall();

        double predatorPressure = calculateLocalPredatorPressure(entity);
        double foodAvailability = 0.5; // Simplification

        Genome.EnvironmentData env = new Genome.EnvironmentData(
            temperature, humidity, predatorPressure, foodAvailability
        );
        env.isNether = level.dimension() == Level.NETHER;
        env.isEnd = level.dimension() == Level.END;

        return env;
    }

    private double calculateLocalPredatorPressure(LivingEntity entity) {
        // Compter les mobs hostiles proches
        long hostileCount = entity.level().getEntitiesOfClass(
            net.minecraft.world.entity.monster.Monster.class,
            entity.getBoundingBox().inflate(32)
        ).size();
        return Math.min(1.0, hostileCount / 20.0);
    }

    /**
     * Annonce une spéciation dans le chat des joueurs.
     */
    private void announceSpeciation(LivingEntity entity, String newLineage, ServerLevel level) {
        String entityName = entity.getType().getDescriptionId();
        String message = String.format(
            "§6§l[ÉVOLUTION]§r §eMutation radicale! Un %s a divergé vers '%s'! §7(Jour %d)",
            entityName, newLineage.split(">")[newLineage.split(">").length - 1], currentDay
        );

        level.getServer().getPlayerList().getPlayers().forEach(player ->
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal(message))
        );

        speciationHistory.computeIfAbsent(entityName, k -> new ArrayList<>())
            .add(new GeneticEvent(GeneticEvent.EventType.SPECIATION, null, 0, currentDay));
    }

    private void logEvolutionStatus() {
        EvolutionMod.LOGGER.info(
            "Bilan évolutif - Jour: {}, Mutations totales: {}, Speciations: {}, Pression: {:.3f}",
            currentDay, totalMutationsWorldwide, speciationEvents, globalEnvironmentalPressure
        );
    }

    // =================== GETTERS ===================

    public long getCurrentDay() { return currentDay; }
    public long getTotalMutationsWorldwide() { return totalMutationsWorldwide; }
    public int getSpeciationEvents() { return speciationEvents; }
    public double getGlobalEnvironmentalPressure() { return globalEnvironmentalPressure; }
    public Map<String, Genome> getSpeciesTemplates() { return Collections.unmodifiableMap(speciesTemplates); }

    public Genome getSpeciesTemplate(String species) {
        return speciesTemplates.getOrDefault(species, null);
    }

    /**
     * Restaure un génome d'espèce depuis la sauvegarde persistante.
     * Appelé uniquement par {@link com.evolutionmod.world.EvolutionDataSavedData#load}.
     */
    public void injectSpeciesTemplate(String speciesName, Genome genome) {
        speciesTemplates.put(speciesName, genome);
        EvolutionMod.LOGGER.debug("Template restauré pour '{}'  ({} mutations)",
                speciesName, genome.getTotalMutations());
    }
}
