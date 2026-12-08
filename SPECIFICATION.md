# Spécification d'AAEngine

> **Document de conception clean-room.** Il décrit l'architecture qu'AAEngine se donne, à partir de sources publiques uniquement (voir la section 1).
>
> Objectif : définir **AAEngine**, un moteur de contenu Paper moderne pour items, blocs, meubles, resource packs, recettes, glyphes et support multi-version.

---

## 0. Résumé exécutif

AAEngine est un **moteur de contenu Minecraft côté serveur** (Paper 26.2), et non un simple plugin d'items custom. Il fabrique ce qu'on voit et ce qui existe dans le monde : items, blocs, meubles, glyphes, pack de ressources.

Il se compose des sous-systèmes suivants :

- registre d'items custom ;
- mécaniques physiques propres au contenu (bloc, meuble), qui exposent des événements ;
- blocs custom ;
- meubles et entités d'affichage ;
- génération, fusion, validation et publication de resource packs ;
- glyphes et polices ;
- recettes custom ;
- couches d'abstraction par version de Minecraft (version bridges) ;
- intégrations optionnelles avec des plugins tiers, par leur API publique ;
- mise à jour des items existants ;
- reload transactionnel et partiel ;
- ordonnancement compatible Folia ;
- convertisseur de configuration depuis d'autres plugins de contenu ;
- publication du pack par plusieurs backends, dont self-host et S3.

Les mécaniques de gameplay (capacités, effets, coûts, commandes) ne font pas partie du périmètre d'AAEngine : elles relèvent du plugin AAItems (voir l'encadré de la section 9).

Les principes de conception sont : peu de singletons globaux, un coût de reload maîtrisé, une surface d'attaque réseau et fichiers réduite, des modules découplés.

---

# 1. Sources de la spécification

Cette spécification s'appuie uniquement sur des sources publiques :

- le format de resource pack de Minecraft et les Data Components (notes de version officielles, Minecraft Wiki) ;
- l'API Paper (Javadoc et documentation officielle), ainsi que Adventure et les autres bibliothèques utilisées, dans leur documentation publique ;
- la documentation publique des plugins de contenu existants, pour le vocabulaire des configurateurs et les formats de fichiers à convertir (section 41) ;
- des essais et observations à l'exécution sur un serveur Paper de test, par exemple le comportement d'un serveur vanilla.

Règle : aucun élément de cette spécification ou du code d'AAEngine n'est tiré de code décompilé ni de l'intérieur d'un binaire tiers (classes, paquets, structures internes, protocoles, algorithmes). Voir la section 62 et `CONTRIBUTING.md`.

Chaque décision de conception doit pouvoir être justifiée par une de ces sources ou par un essai documenté.

---

# 2. Vue d'ensemble de l'architecture

Domaines fonctionnels d'AAEngine :

```text
config       configuration typée, chargement, validation
registre     items, blocs, meubles, glyphes, recettes, sons
mécaniques   mécaniques physiques du contenu (bloc, meuble), événements
pack         compilation, validation, publication du resource pack
versions     version bridges, détection de la version de Minecraft
recettes     codecs et enregistrement des recettes
glyphes      polices, allocation Unicode, GIF animés
intégrations modules optionnels contre l'API publique de plugins tiers
commandes    commandes Brigadier, diagnostics
```

Architecture fonctionnelle :

```text
                      ┌─────────────────────┐
                      │      AAEngine       │
                      │     Bootstrap       │
                      └──────────┬──────────┘
                                 │
       ┌─────────────────────────┼─────────────────────────┐
       │                         │                         │
       ▼                         ▼                         ▼
┌──────────────┐         ┌──────────────┐         ┌──────────────┐
│ Config Core  │         │ Version      │         │ Integrations │
│              │         │ bridges      │         │              │
└──────┬───────┘         └──────┬───────┘         └──────────────┘
       │                         │
       ▼                         ▼
┌───────────────────────────────────────────────────────────┐
│                     Content Registry                      │
│  Items │ Blocks │ Furniture │ Glyphs │ Recipes │ Sounds  │
└──────────────────────────┬────────────────────────────────┘
                           │
                           ▼
                 ┌───────────────────┐
                 │ Mécaniques        │
                 │ physiques + events│
                 └─────────┬─────────┘
                           │
        ┌──────────────────┴───────────────────┐
        ▼                                      ▼
┌─────────────────┐                   ┌────────────────────┐
│ Runtime          │                   │ Resource Pack      │
│ events/entities  │                   │ compiler pipeline  │
└─────────────────┘                   └─────────┬──────────┘
                                               │
                                               ▼
                                      ┌────────────────────┐
                                      │ Pack distribution  │
                                      │ selfhost/S3/etc.   │
                                      └────────────────────┘
```

## 2.1 Intégrations envisagées

AAEngine envisage des intégrations avec les plugins suivants, chacune écrite contre l'API publique du plugin concerné et isolée dans un module `integration-*` (liste de travail, rien n'est implémenté, chaque entrée est à confirmer avant d'être planifiée) :

- protection et territoires : WorldGuard, Lands, HuskClaims, HuskTowns, Towny, Factions, PlotSquared, BentoBox, BlockLocker ;
- édition de monde : WorldEdit, AxiomPaper ;
- contenu et modèles : ModelEngine, MythicMobs, MythicCrucible, MMOItems ;
- affichage : PlaceholderAPI, TAB ;
- compatibilité de protocole : ViaVersion, ViaBackwards, ViaRewind ;
- anti-triche : Spartan, Vulcan.

AAEngine ne charge aucune de ces intégrations dans le core.

---

# 3. Nommage et vocabulaire d'AAEngine

Namespace :

```text
dev.aaengine
```

Composants principaux :

| Composant AAEngine | Rôle |
|---|---|
| `AAEnginePlugin` | entrée Paper |
| `AAEngineBootstrap` | bootstrap Paper |
| `AAEngineLoader` | dépendances et runtime |
| `AAItemRegistry` | registre d'items |
| `AABlockRegistry` | blocs custom |
| `AAFurnitureRegistry` | meubles au runtime |
| `AAPackService` | API resource pack |
| `AAPackCompiler` | build du pack |
| `AAMechanicRegistry` | factories, listeners et tâches des mécaniques physiques |
| `AAConfigService` | chargement des configurations |
| `AARecipeRegistry` | recettes |
| `AAVersionBridgeRegistry` | implémentations par version |
| `AAVersionBridge` | interface d'abstraction de version |

Le nom `Engine` est assumé : les API doivent pouvoir être consommées par d'autres plugins sans dépendre d'implémentations internes.

---

# 4. Structure du projet recommandée

Au lieu d’un seul module énorme :

```text
AAEngine/
├─ build.gradle.kts
├─ settings.gradle.kts
├─ gradle.properties
├─ engine-api/
├─ engine-core/
├─ engine-paper/
├─ engine-items/
├─ engine-mechanics/
├─ engine-blocks/
├─ engine-furniture/
├─ engine-recipes/
├─ engine-pack/
├─ engine-fonts/
├─ engine-integrations/
│  ├─ integration-worldedit/
│  ├─ integration-worldguard/
│  ├─ integration-placeholderapi/
│  ├─ integration-modelengine/
│  └─ ...
├─ engine-version-common/
├─ engine-version-1_21_x/
├─ engine-version-26_x/
├─ engine-testkit/
└─ docs/
```

## Pourquoi séparer ?

Cela permet :

- compilation plus rapide ;
- API stable ;
- bridges NMS remplaçables ;
- tests unitaires sans Paper complet ;
- intégrations optionnelles réellement optionnelles ;
- réduction du classpath runtime ;
- possibilité de publier `engine-api` séparément.

---

# 5. Cycle de vie du plugin

Cycle de vie visé pour AAEngine.

## 5.1 Phase `onLoad`

AAEngine doit déplacer les opérations dépendantes de plugins tiers hors de `onLoad` lorsque possible.

Séquence cible :

```text
BOOTSTRAP
  ↓
VERSION DETECTION
  ↓
STATIC CONFIG LOAD
  ↓
SERVICE GRAPH CREATION
  ↓
PAPER ENABLE
  ↓
CONTENT SNAPSHOT LOAD
  ↓
PACK COMPILE
  ↓
RUNTIME LISTENERS START
```

## 5.2 Phase `onEnable`

Pendant `onEnable`, AAEngine doit démarrer :

- la couche de protection ;
- le reload initial ;
- le mode debug ;
- le compilateur de pack ;
- les listeners d’update d’items ;
- les métriques ;
- les mécaniques physiques du contenu ;
- les backends de publication du pack ;
- les intégrations optionnelles ;
- les tâches différées.

### Risque architectural

Un `onEnable()` qui orchestre autant de domaines devient difficile à tester et à rollback.

### AAEngine recommandé

Créer un orchestrateur :

```kotlin
interface EngineStage {
    fun start(context: EngineContext): StageResult
    fun stop(context: EngineContext)
}
```

Stages :

```text
ConfigStage
VersionBridgeStage
RegistryStage
MechanicsStage
PackStage
IntegrationStage
RuntimeStage
```

Chaque stage doit pouvoir échouer proprement sans laisser l’engine dans un état partiellement initialisé.

---

# 6. Reload : point critique

AAEngine expose plusieurs chemins de reload :

```text
reload all
reload items
reload pack
reload recipes
reload configs
```

Le reload complet recharge notamment :

- la configuration ;
- les polices ;
- les sons ;
- les profils de pack (multipack) ;
- les items, blocs, meubles et recettes.

## Problème classique

Modifier plusieurs singletons et maps en place peut produire :

- états intermédiaires ;
- items visibles avant la fin du parsing ;
- recipes cohérentes avec l’ancienne config mais items de la nouvelle ;
- pack généré sur un snapshot incomplet ;
- races entre CompletableFuture et thread serveur.

## AAEngine : reload transactionnel

Le reload doit fonctionner ainsi :

```text
FILES
  ↓
PARSE
  ↓
VALIDATE
  ↓
COMPILE SNAPSHOT
  ↓
PREPARE RESOURCE PACK
  ↓
ATOMIC SWAP
  ↓
POST-RELOAD EVENTS
```

Pseudo-architecture :

```kotlin
data class EngineSnapshot(
    val items: ItemSnapshot,
    val blocks: BlockSnapshot,
    val furniture: FurnitureSnapshot,
    val recipes: RecipeSnapshot,
    val fonts: FontSnapshot,
    val packModel: PackSnapshot
)
```

Puis :

```kotlin
snapshotRef.set(newSnapshot)
```

Aucune registry runtime ne doit être mutée progressivement pendant le parsing.

---

# 7. Système d’items

Le registre d’AAEngine maintient les structures suivantes :

- map fichier → item IDs → builders ;
- liste ordonnée des noms ;
- liste ordonnée des builders ;
- map directe ID → builder ;
- callbacks de mise à jour ;
- items externes enregistrés par d’autres plugins ;
- cache des sections de configuration ;
- future de chargement asynchrone.

API interne du registre :

```text
exists(id)
exists(itemStack)
idOf(itemStack)
definition(id)
create(id)
update(itemStack)
load()
reload(id)
register(owner, definition)
unregisterAll(owner)
onUpdate(callback)
```

## AAEngine Item API

```kotlin
interface AAItemService {
    fun exists(id: Key): Boolean
    fun definition(id: Key): AAItemDefinition?
    fun create(id: Key, amount: Int = 1): ItemStack
    fun idOf(stack: ItemStack): Key?
    fun update(stack: ItemStack): UpdateResult
}
```

Éviter d’exposer `ItemBuilder` mutable publiquement.

Préférer :

```kotlin
data class AAItemDefinition(...)
```

immutable.

## Identification d’item

Utiliser un `NamespacedKey` dans le PDC :

```text
aaengine:item_id
```

Ajouter :

```text
aaengine:schema_version
```

pour permettre les migrations.

---

# 8. Format item recommandé

Le format d’item d’AAEngine suit le vocabulaire vanilla (matériau, Data Components, modèle d’item) et un style homogène : casse uniforme, identifiants pleinement namespacés.

## Format AAEngine proposé

```yaml
id: aaengine:forest_axe

item:
  material: NETHERITE_AXE
  name: "<green>Forest Axe"
  lore: []

components:
  unbreakable: false

model:
  item_model: aaengine:forest_axe

mechanics:
  commands:
    enabled: false
```

Un fichier peut contenir plusieurs items, mais chaque item doit avoir un ID pleinement namespacé.

---

# 9. Mechanics Engine

> **Décision du 08/12/2026.** Les mécaniques de gameplay (capacités, effets, coûts, commandes) relèvent du plugin AAItems. AAEngine ne garde que les mécaniques physiques propres au contenu (bloc, meuble) et expose des événements. Voir `docs/refonte/REFONTE.md`, section 3.1. La catégorie « Gameplay » listée plus bas est donc reprise par AAItems.

AAEngine utilise les concepts suivants :

```text
AAMechanic
AAMechanicFactory
AAMechanicRegistry
```

`AAMechanicRegistry` maintient :

```text
factory par mechanic ID
tasks par mechanic ID
listeners par mechanic ID
```

Une `AAMechanicFactory` :

- possède un ID ;
- parse une section YAML ;
- crée une mechanic ;
- garde la mechanic associée à un item ;
- peut enregistrer ses listeners.

## Catégories de mécaniques

Catégories majeures :

### Custom blocks

```text
noteblock
stringblock
chorusblock
saplings
stackable blocks
directional blocks
log stripping
beacon behavior
custom sounds
```

### Furniture

```text
hitboxes
seats
beds
storage
lights
doors
states
particles
text entities
evolution
rotatable
connectable
preview
culling
jukebox
ModelEngine compatibility
```

### Gameplay

```text
harvesting
smelting
repair
trident
backpack
soulbound
armor effects
commands
custom events
item type
misc
```

## AAEngine mechanics API

```kotlin
interface AAMechanicFactory<T : AAMechanic> {
    val id: Key
    fun parse(ctx: MechanicParseContext): T
    fun validators(): List<MechanicValidator>
}
```

```kotlin
interface AAMechanic {
    val itemId: Key
}
```

Lifecycle :

```kotlin
interface RuntimeMechanic {
    fun start(runtime: RuntimeContext)
    fun stop()
}
```

## Amélioration importante

Les listeners et tasks doivent être gérés par un `MechanicScope` :

```kotlin
interface MechanicScope : AutoCloseable {
    fun listen(listener: Listener)
    fun schedule(task: ScheduledTask)
    override fun close()
}
```

La désactivation d’une mechanic ferme automatiquement son scope.

---

# 10. Custom Blocks

AAEngine prévoit trois familles de blocs porteurs :

```text
NoteBlock
String/Tripwire-like block
ChorusPlant-based block
```

L’API de blocs expose :

```text
isCustomBlock(block)
place(id, location)
remove(location)
blockData(id)
customBlockMechanic(...)
```

## AAEngine

Créer une abstraction générique :

```kotlin
interface AABlockBackend {
    val type: BlockBackendType
    fun allocate(definition: AABlockDefinition): BlockStateHandle
    fun resolve(block: Block): Key?
    fun place(id: Key, location: Location): PlaceResult
    fun remove(location: Location): RemoveResult
}
```

Backends possibles :

```text
NOTE_BLOCK
TRIPWIRE
CHORUS
DISPLAY_ENTITY
VANILLA_COMPONENT
```

Le choix du backend ne doit pas être visible dans l’API principale.

---

# 11. Furniture

Le sous-système furniture est l’un des plus complexes.

L’API de meubles doit permettre de :

```text
identifier un furniture par location/item/entity
retrouver l’ItemDisplay racine
placer
retirer
récupérer la mechanic
changer l’item affiché
rafraîchir l’affichage
teinter
allumer/éteindre
mettre à jour
convertir
trouver le furniture visé par un joueur
```

## Composition d’un meuble

Un furniture peut inclure :

- `ItemDisplay` principal ;
- barrières ou hitboxes ;
- sièges ;
- lits ;
- lumière ;
- stockage ;
- jukebox ;
- texte ;
- particules ;
- états ;
- porte ;
- rotation ;
- placement limité ;
- évolution ;
- ModelEngine ;
- culling.

## Exemple de configuration

Configuration conceptuelle :

```yaml
furniture:
  placement:
    floor: true
    wall: false
    roof: false
  hitbox:
    barriers:
      - "0,0,0"
  seats:
    - "0,0,0"
  sounds:
    place: block.wood.place
    break: block.wood.break
```

## AAEngine furniture model

```kotlin
data class AAFurnitureDefinition(
    val id: Key,
    val model: Key,
    val transform: TransformDefinition,
    val hitbox: HitboxDefinition?,
    val seats: List<SeatDefinition>,
    val lights: List<LightDefinition>,
    val states: Map<String, FurnitureStateDefinition>,
    val behaviors: List<FurnitureBehaviorDefinition>
)
```

### Optimisation indispensable

Ne jamais rechercher les furniture en scannant les entités d’un chunk à chaque interaction.

Maintenir :

```text
world UUID + entity ID -> FurnitureInstance
chunk key -> set<FurnitureInstanceId>
block position -> FurnitureInstanceId
```

avec invalidation sur :

```text
chunk unload
entity removal
furniture break
world unload
```

---

# 12. Culling furniture

AAEngine dispose d’un gestionnaire de culling des meubles, exécuté par une tâche dédiée. Il repose sur :

- index spatial par chunk ;
- distance squared, jamais `sqrt` dans les hot loops ;
- updates différentielles quand le joueur change de chunk ;
- budget maximum d’entités envoyées par tick ;
- cache des packets statiques ;
- aucune reconstruction d’ItemStack dans la boucle de culling.

Option avancée :

```text
viewer-specific visibility graph
```

pour masquer des furniture individuellement sans supprimer les entités réelles côté serveur.

---

# 13. Resource Pack Pipeline

Le compilateur de pack d’AAEngine doit pouvoir :

- importer un pack requis ;
- importer un pack par défaut ;
- importer des packs externes ;
- importer le contenu généré par ModelEngine (intégration envisagée) ;
- ajouter glyphes ;
- ajouter sounds ;
- ajouter langues ;
- générer atlas ;
- générer modèles ;
- adapter le pack au `pack_format` de la version cible ;
- valider ;
- obfusquer ;
- compresser ;
- uploader.

## AAEngine : compilation par DAG

Ne pas faire un pipeline monolithique de 20 étapes codées en dur.

```kotlin
interface PackStage {
    val id: String
    val dependencies: Set<String>
    suspend fun execute(ctx: PackBuildContext): StageOutput
}
```

Exemple :

```text
LoadSources
  ├─> ParseItems ─> GenerateItemModels
  ├─> ParseFonts ─> GenerateFonts
  ├─> ParseSounds ─> GenerateSounds
  └─> ParseFurniture ─> GeneratePreviewModels

GenerateItemModels
GenerateFonts
GenerateSounds
GeneratePreviewModels
       ↓
     Merge
       ↓
     Atlas
       ↓
    Validate
       ↓
    Optimize
       ↓
   Obfuscate?
       ↓
     Build ZIP
       ↓
      Upload
```

---

# 14. Compilation incrémentale du pack

Le plus gros gain potentiel pour AAEngine.

Chaque entrée doit être hashée :

```text
SHA-256(path + content + relevant config)
```

Cache :

```text
.cache/pack/
  manifests/
  models/
  textures/
  fonts/
  sounds/
```

Si seul :

```text
items/swords.yml
```

change, AAEngine ne doit pas retraiter toutes les textures, GIFs et fonts.

## Build manifest

```json
{
  "schema": 1,
  "inputs": {
    "items/swords.yml": "sha256:...",
    "assets/aaengine/textures/item/sword.png": "sha256:..."
  },
  "outputs": {
    "assets/aaengine/models/item/sword.json": "sha256:..."
  }
}
```

---

# 15. Pack Validation

AAEngine expose des réglages de validation séparés pour :

```text
models
fonts
atlas
languages
mipmap
UV clamping
```

AAEngine doit produire un rapport structuré :

```text
ERROR
WARN
INFO
```

Exemple :

```text
PACK-E104 Missing texture
asset: aaengine:item/forest_sword
model: assets/aaengine/models/item/forest_sword.json
reference: aaengine:item/forest_sword
```

La validation doit être exécutable indépendamment :

```text
/aaengine validate
```

et idéalement en CI.

---

# 16. Obfuscation du pack

L’obfuscation du pack d’AAEngine remappe :

- textures ;
- modèles ;
- sons ;
- namespaces ;
- equipment layers ;
- references atlas/font/blockstate/items.

AAEngine doit considérer cette fonctionnalité comme **protection légère**, pas comme DRM.

Ne jamais promettre qu’un pack client peut rester secret : Minecraft doit télécharger les assets pour les afficher.

Le mapping d’obfuscation doit être stable entre builds lorsque le contenu ne change pas afin d’améliorer le cache client/CDN.

---

# 17. Distribution du resource pack

AAEngine distribue le pack via une interface de publication :

```kotlin
interface PackPublisher {
    suspend fun publish(pack: BuiltPack): PublishedPack
}
```

```kotlin
data class PublishedPack(
    val url: URI,
    val sha1: String,
    val metadata: Map<String, String>
)
```

Backends :

```text
LocalHttpPublisher
S3Publisher
ExternalPublisher
NoopPublisher
```

---

# 18. Sécurité - Resource Pack / Réseau

AAEngine a plusieurs fonctionnalités réseau sensibles :

- import depuis URL ;
- téléchargement d’assets ;
- self-host HTTP ;
- upload S3 ;
- credentials externes ;
- imports de packs.

AAEngine doit appliquer les protections suivantes.

## 18.1 Anti-SSRF

Pour les URLs configurables :

Bloquer par défaut :

```text
127.0.0.0/8
10.0.0.0/8
172.16.0.0/12
192.168.0.0/16
169.254.0.0/16
::1
fc00::/7
fe80::/10
```

sauf opt-in explicite.

Revalider l’IP après chaque redirect.

Limiter les redirects.

## 18.2 Limites téléchargements

```text
connect timeout
read timeout
max compressed bytes
max decompressed bytes
max files
max depth
max redirects
```

## 18.3 Zip Slip

Avant extraction :

```kotlin
val target = root.resolve(entry.name).normalize()
require(target.startsWith(root))
```

Refuser :

```text
../
absolute paths
symlinks sortant du dossier
```

## 18.4 Zip bombs

Limiter :

```text
ratio compression
nombre d’entrées
poids décompressé cumulé
poids individuel
```

## 18.5 Secrets

Les clés S3/API ne doivent pas être stockées en clair dans un YAML partagé.

Support :

```text
ENV
system properties
secret file avec permissions strictes
external secret provider
```

Exemple :

```yaml
s3:
  access_key: ${ENV:AAENGINE_S3_ACCESS_KEY}
  secret_key: ${ENV:AAENGINE_S3_SECRET_KEY}
```

---

# 19. Self-host HTTP

Le serveur de pack interne doit :

- binder explicitement sur une adresse ;
- avoir une limite de connexions ;
- limiter les threads ;
- mettre des headers corrects ;
- utiliser ETag ;
- supporter cache immutable si hash dans URL ;
- ne servir qu’un ensemble de paths connus ;
- refuser tout path traversal ;
- ne jamais exposer le data folder ;
- logger sans exposer token ou secret.

URL recommandée :

```text
/pack/<sha256>/resourcepack.zip
```

et pas :

```text
/download?path=...
```

---

# 20. Glyphes, fonts et GIF

Le sous-système de glyphes couvre les glyphes statiques, les glyphes animés (par shader ou par sprites), les décalages (shift), les balises de texte associées et la conversion des GIF.

AAEngine doit séparer :

```text
FontDefinition
GlyphDefinition
GlyphAllocator
AnimatedGlyphCompiler
TextTagResolver
```

## Allocation Unicode

L’allocation automatique doit être persistée.

Ne jamais réassigner aléatoirement les codepoints lors d’un reload, sinon les composants stockés dans des inventaires/livres peuvent devenir incohérents.

Créer :

```text
.glyph-map.json
```

avec mapping stable.

---

# 21. Sons

Le format de sons d’AAEngine couvre, à partir de `sounds.json` vanilla :

```text
id
sound / sounds
stream
preload
volume
pitch
weight
attenuation_distance
jukebox_playable
```

Syntaxe AAEngine :

```yaml
sounds:
  aaengine:music.example:
    files:
      - aaengine:music/example
    stream: true
    preload: false
    jukebox:
      comparator_output: 15
      length_seconds: 120
```

Le compiler produit automatiquement `sounds.json`.

---

# 22. Custom Armor

AAEngine génère les modèles et couches d’équipement et gère :

- armor classique ;
- elytra ;
- wolf armor ;
- llama armor ;
- horse armor.

AAEngine doit utiliser une définition équipement indépendante de l’item :

```yaml
equipment_sets:
  forest:
    humanoid: aaengine:equipment/forest
    humanoid_leggings: aaengine:equipment/forest_leggings
```

Puis :

```yaml
forest_chestplate:
  equipment_set: forest
```

Cela évite de dupliquer la définition du set sur les pièces.

---

# 23. Recipes

AAEngine prend en charge les types de recettes suivants :

```text
shaped
shapeless
furnace
blasting
smoking
campfire
stonecutting
smithing
anvil
brewing
crafter
transmute
```

## AAEngine

Créer un codec par type :

```kotlin
interface RecipeCodec<T : AARecipe> {
    val type: Key
    fun decode(node: ConfigNode): T
    fun register(recipe: T, runtime: RecipeRuntime)
}
```

Ne pas mélanger parsing YAML et enregistrement Bukkit.

---

# 24. NMS / multi-version

Version cible actuelle : Paper 26.2. Le support d’autres versions (famille 1.21.x, autres 26.x) est un point de conception ouvert (section 59).

Fonctions que les bridges doivent exposer :

```text
packet handler
item utils
block utils
player utils
recipe utils
creative inventory
custom entity handler
furniture packet manager
resource pack format
datapack format
block-state correction
chunk access
occlusion checks
```

## AAEngine version bridge

```kotlin
interface AAVersionBridge {
    val minecraftVersion: MinecraftVersion

    val packets: PacketBridge
    val items: ItemBridge
    val blocks: BlockBridge
    val players: PlayerBridge
    val furniture: FurnitureBridge
    val recipes: RecipeBridge

    fun resourcePackFormat(): PackFormat
    fun datapackFormat(): Int
}
```

## Optimisation maintenance

Ne pas dupliquer 95 % des classes pour chaque `R`.

Faire :

```text
engine-version-common
  ↓
version-specific adapters uniquement quand mapping/packet change
```

Les transformations partagées doivent vivre dans `common`.

---

# 25. Packets et Netty

L’injection Netty est un choix de dernier recours : si elle est utilisée, elle doit être isolée dans un composant dédié et pouvoir être désactivée par configuration.

## AAEngine

Principe :

1. utiliser Paper API lorsque possible ;
2. utiliser ProtocolLib-like abstraction si choisi ;
3. injection Netty directe uniquement quand indispensable ;
4. retrait garanti du handler sur disconnect/reload/disable ;
5. aucun travail lourd dans l’event loop Netty.

Ne jamais :

```text
parser YAML
lecture disque
HTTP
compression
construction massive de pack
```

dans un channel handler.

---

# 26. Threading et Folia

AAEngine vise le support de Folia (`folia-supported: true`) via une couche d’ordonnancement dédiée.

AAEngine doit formaliser les contextes d’exécution.

```kotlin
interface EngineScheduler {
    fun global(task: () -> Unit)
    fun region(location: Location, task: () -> Unit)
    fun entity(entity: Entity, task: () -> Unit)
    fun async(task: () -> Unit)
}
```

Règle :

```text
Parsing fichiers          -> async
Hashing/compression       -> async
HTTP/S3                   -> async
Bukkit entity mutation    -> region/entity scheduler
Registry atomic swap      -> global safe point
```

Chaque service doit documenter son thread contract.

---

# 27. Configuration

Les réglages d’AAEngine couvrent notamment :

```text
debug
language
text formatting
glyphs
item updates
furniture
recipes
pack generation
pack validation
pack import
pack obfuscation
pack server
S3
selfhost
pack sending
```

Le problème d’un enum géant de settings est qu’il finit par devenir un registre global de toutes les fonctionnalités.

## AAEngine config typée

```kotlin
data class EngineConfig(
    val core: CoreConfig,
    val items: ItemConfig,
    val furniture: FurnitureConfig,
    val pack: PackConfig,
    val security: SecurityConfig,
    val integrations: IntegrationConfig
)
```

Validation au démarrage.

Si invalide :

```text
fail fast
+ chemin précis
+ valeur reçue
+ valeur attendue
```

---

# 28. Gestion des erreurs

Ne pas avaler les erreurs avec des `runCatching` généraux sur de gros blocs.

AAEngine doit avoir des erreurs structurées :

```kotlin
sealed interface EngineFailure
```

Exemples :

```text
ConfigFailure
ItemParseFailure
PackBuildFailure
PackPublishFailure
VersionUnsupportedFailure
IntegrationFailure
```

Chaque erreur inclut :

```text
code
module
message
cause
source file
config path
suggestion
```

---

# 29. API publique

L’API doit être petite et stable.

```kotlin
interface AAEngine {
    val items: AAItemService
    val blocks: AABlockService
    val furniture: AAFurnitureService
    val recipes: AARecipeService
    val packs: AAPackService
    val mechanics: AAMechanicService
}
```

Provider :

```kotlin
AAEngineProvider.get()
```

Éviter que les plugins externes accèdent directement aux classes internes.

---

# 30. API externe d’items

AAEngine permet à un plugin externe d’enregistrer dynamiquement des items et de les retirer par propriétaire :

```kotlin
val handle = engine.items.register(
    owner = plugin,
    definition = definition
)
```

Puis :

```kotlin
handle.close()
```

Tous les registrations externes doivent être automatiquement supprimés quand le plugin propriétaire est désactivé.

---

# 31. Events

Événements prévus :

```text
items loaded
pre items load
mechanics registered
custom block place/break/damage/interact/drop
furniture place/break/damage/interact/drop
resource pack pre/post generate
resource pack upload/finished
```

AAEngine doit distinguer :

```text
mutable pre-event
immutable post-event
```

Exemple :

```text
AAItemRegistryPreCommitEvent
AAItemRegistryCommittedEvent
AAPackBuildStartedEvent
AAPackBuildFinishedEvent
```

---

# 32. Commands

AAEngine utilise les commandes Brigadier de Paper. Arborescence :

```text
/aaengine
  info
  item
  block
  furniture
  glyph
  recipe
  pack
    build
    publish
    send
    validate
  reload
    all
    items
    pack
    recipes
    configs
  debug
  diagnostics
```

Permissions :

```text
aaengine.admin
aaengine.command.item
aaengine.command.reload
aaengine.command.pack
aaengine.command.debug
```

---

# 33. Diagnostics

Créer une commande :

```text
/aaengine diagnostics
```

Rapport :

```text
AAEngine version
Minecraft/Paper version
Java version
Folia oui/non
Version bridge sélectionné
Items chargés
Blocks chargés
Furniture chargés
Recipes chargées
Pack hash
Pack size
Pack build time
Pack publisher
Integrations actives
Async queues
Memory cache sizes
```

Le dump doit automatiquement masquer :

```text
passwords
API keys
S3 secret/access keys
tokens
signed URLs
```

---

# 34. Sécurité - Commands mechanic

Une mechanic permettant d’exécuter des commandes est extrêmement sensible.

Le moteur doit différencier :

```text
PLAYER_COMMAND
CONSOLE_COMMAND
```

et appliquer :

- liste d’actions autorisées ;
- placeholders explicitement échappés ;
- refus des retours ligne ;
- refus des séparateurs injectables ;
- permission explicite ;
- rate limit par item/joueur ;
- possibilité de désactiver entièrement les console commands.

Ne jamais concaténer directement du texte utilisateur dans une commande console.

Note : depuis la décision du 08/12/2026 (section 9), les commandes déclenchées par un item relèvent d’AAItems. Ces règles décrivent le niveau de sécurité attendu partout où une commande est exécutée à partir d’une configuration.

---

# 35. Sécurité - Config expressions

Si AAEngine introduit un langage d’expression, **ne pas exposer un langage d’expression complet (de type SpEL)** sur des fichiers non fiables.

Préférer un DSL fermé :

```text
player.level >= 10
permission("vip")
world == "spawn"
```

avec AST interne.

Interdire :

```text
reflection
class lookup
method invocation arbitraire
filesystem
runtime execution
```

---

# 36. Optimisations CPU

Priorité élevée :

1. snapshots immutables ;
2. indexes directs par Key ;
3. pas de scan de toutes les entités ;
4. cache des transformations furniture ;
5. cache ItemStack templates puis clone ;
6. cache parsing MiniMessage si texte constant ;
7. resource pack incrémental ;
8. debounce des rebuilds ;
9. batching des packets ;
10. travail disque/compression hors thread serveur.

---

# 37. Optimisations mémoire

Ne pas garder simultanément :

```text
raw YAML
ConfigSection complète
Builder mutable
ItemStack généré
JSON pack intermédiaire
ZIP pack
```

pour chaque item si inutile.

Pipeline recommandé :

```text
YAML
 ↓ parse
Definition immutable
 ↓ compile
Runtime representation
```

Puis libérer l’AST/config brute si le hot reload ciblé n’en a pas besoin.

---

# 38. Performance du registre

FastUtil est pertinent pour certains hot paths. AAEngine doit choisir ses structures selon l’usage et non systématiquement.

Exemple :

```text
Key -> definition         HashMap / Object2ObjectMap
entityId -> furniture     Int2ObjectMap
chunkLong -> instances    Long2ObjectMap
blockPosLong -> instance  Long2ObjectMap
```

Pour des registres de quelques centaines d’items, la simplicité peut être plus importante que quelques nanosecondes.

---

# 39. Persistence et versioning

Tout PDC AAEngine doit contenir un schema version.

Exemple :

```text
aaengine:item_id = aaengine:forest_sword
aaengine:schema = 3
```

Migrations :

```kotlin
interface ItemMigration {
    val from: Int
    val to: Int
    fun migrate(stack: ItemStack): ItemStack
}
```

La mise à jour d’items ne doit pas écraser automatiquement les données runtime personnalisées d’un autre plugin.

---

# 40. Multipack

AAEngine prévoit des profils de pack activables par joueur, avec les notions :

```text
required
default
conflicts_with
menu
TOGGLE
CYCLING
```

Modèle :

```text
PackProfile
PackLayer
PackVariant
```

Exemple :

```yaml
profiles:
  default:
    layers:
      - core
  pastel:
    layers:
      - core
      - style_pastel
```

Le pack final d’un joueur est identifié par :

```text
hash(sorted layer IDs + versions)
```

et doit être caché.

---

# 41. Conversion depuis d’autres moteurs

AAEngine prévoit un **convertisseur de configuration** (prévu, non implémenté). Il lit les fichiers YAML et les ressources (textures, modèles, sons) qu’un serveur possède déjà dans ses propres dossiers, selon les formats décrits dans la documentation publique des plugins de contenu existants (Oraxen, ItemsAdder, Nexo), et écrit le format AAEngine. Il produit un rapport de ce qui n’a pas pu être converti.

Le convertisseur n’inspecte aucun jar et ne dépend d’aucun code de ces plugins : seules les données de configuration comptent.

AAEngine isole ces conversions en outils séparés (un par format source, par exemple `aaengine-migrator-oraxen`, `aaengine-migrator-itemsadder`). Ils ne font pas partie du chemin runtime normal.

Règles de sécurité :

- chemins confinés au dossier du serveur (section 51), aucune lecture hors de ce dossier ;
- limites de taille et de nombre de fichiers lus ;
- aucun téléchargement ;
- mode simulation par défaut : rien n’est écrit tant que l’écriture n’est pas demandée explicitement ;
- rien n’est écrasé : la sortie va dans un dossier dédié, et tout fichier existant est conservé.

Commande prévue (forme à confirmer) :

```text
/aaengine migrate <source>          # simulation (défaut)
/aaengine migrate <source> --apply  # écriture dans migrations/
```

Sortie :

```text
report.json    éléments convertis, ignorés, non convertibles, avec la raison
converted/     fichiers au format AAEngine
```

Les éléments qui n’ont pas d’équivalent dans AAEngine, notamment les comportements de gameplay qui relèvent d’AAItems (section 9), sont listés dans le rapport sans être convertis.
---

# 42. Compatibilité WorldEdit

AAEngine prévoit une intégration WorldEdit dédiée (API publique de WorldEdit), composée de :

```text
CustomBlocksFactory
WorldEdit extent
processor
handlers
listener
```

AAEngine doit représenter chaque custom block avec une forme sérialisable stable permettant :

```text
copy/paste
schematics
undo/redo
```

Il ne faut pas dépendre uniquement du BlockData vanilla si celui-ci ne représente pas l’ID AAEngine.

---

# 43. Compatibilité WorldGuard / protections

Les appels placement/break/interact doivent passer par une abstraction :

```kotlin
interface ProtectionService {
    fun canPlace(player: Player, location: Location): Boolean
    fun canBreak(player: Player, location: Location): Boolean
    fun canInteract(player: Player, location: Location): Boolean
}
```

Puis adaptateurs :

```text
WorldGuard
Lands
HuskClaims
Towny
Factions
PlotSquared
BentoBox
```

Politique par défaut en cas d’erreur d’intégration : configurable, mais documentée.

---

# 44. Test strategy

## Unit tests

Tester :

```text
config codecs
item definitions
mechanic parsing
pack graph
hash/cache
security URL validation
zip extraction
migration
```

## Integration tests

Avec MockBukkit quand possible.

## E2E Paper

Lancer de vrais serveurs de test :

```text
Paper 1.21.x
Folia compatible target
versions modernes supportées
```

Scénarios :

```text
place/break block
place/remove furniture
seat
storage
reload while players online
pack rebuild
pack resend
recipe craft
chunk unload/reload
restart persistence
```

---

# 45. CI recommandée

GitHub Actions :

```text
compile
unit tests
ktlint/detekt
spotbugs si Java
resource pack fixture tests
integration tests
security checks
dependency review
```

Build matrix uniquement sur JDK supportés.

Ne pas compiler chaque bridge NMS contre des dépendances dynamiques non verrouillées.

Utiliser dependency locking.

---

# 46. Templates de développement

## 46.1 Template mechanic

```kotlin
class ExampleMechanicFactory : AAMechanicFactory<ExampleMechanic> {
    override val id = Key.key("aaengine:example")

    override fun parse(ctx: MechanicParseContext): ExampleMechanic {
        return ExampleMechanic(
            itemId = ctx.itemId,
            value = ctx.node.node("value").getInt(0)
        )
    }
}
```

## 46.2 Template service

```kotlin
interface EngineService {
    fun start()
    fun stop()
}
```

## 46.3 Template event-safe runtime

```kotlin
class ExampleRuntime(
    private val scheduler: EngineScheduler,
    private val scope: MechanicScope
) {
    fun start() {
        scope.listen(ExampleListener())
    }
}
```

---

# 47. Template item AAEngine

```yaml
items:
  forest_sword:
    item:
      material: NETHERITE_SWORD
      name: "<green>Forest Sword"
      lore:
        - "<gray>A weapon from the old forest."

    model:
      item_model: aaengine:forest_sword

    mechanics:
      soulbound:
        enabled: true
```

---

# 48. Template furniture AAEngine

```yaml
items:
  chair:
    item:
      material: PAPER
      name: "<gold>Chair"

    model:
      item_model: aaengine:chair

    mechanics:
      furniture:
        placement:
          floor: true
          wall: false
          ceiling: false

        rotation:
          mode: STRICT

        hitbox:
          blocks:
            - [0, 0, 0]

        seats:
          - position: [0.0, 0.0, 0.0]
```

---

# 49. Template custom block AAEngine

```yaml
items:
  basalt_bricks:
    item:
      material: PAPER
      name: "Basalt Bricks"

    mechanics:
      block:
        backend: AUTO
        hardness: 2.0
        blast_resistance: 6.0
        tool:
          type: PICKAXE
          minimum_tier: STONE
```

`AUTO` laisse AAEngine choisir le backend compatible avec la version.

---

# 50. Design des dossiers utilisateur

```text
plugins/AAEngine/
├─ config.yml
├─ security.yml
├─ items/
├─ mechanics/
├─ recipes/
├─ glyphs/
├─ sounds.yml
├─ languages/
├─ pack/
│  ├─ assets/
│  ├─ external/
│  └─ templates/
├─ cache/
├─ logs/
└─ migrations/
```

Les fichiers générés doivent être séparés des fichiers utilisateurs.

---

# 51. Politique de chemins fichiers

Tous les chemins de config doivent être résolus sous un root autorisé.

```kotlin
fun safeResolve(root: Path, relative: String): Path {
    val result = root.resolve(relative).normalize()
    require(result.startsWith(root))
    return result
}
```

Pas d’accès arbitraire au filesystem via YAML.

---

# 52. Observabilité

Chaque build pack doit mesurer :

```text
parse_ms
generate_models_ms
generate_fonts_ms
atlas_ms
validate_ms
compress_ms
upload_ms
total_ms
input_files
output_files
zip_size
cache_hits
cache_misses
```

Commande :

```text
/aaengine debug timings
```

---

# 53. Logging

Catégories :

```text
BOOT
CONFIG
ITEMS
MECHANICS
BLOCKS
FURNITURE
PACK
NETWORK
VERSION
INTEGRATION
SECURITY
```

Mode debug sélectif :

```yaml
debug:
  categories:
    - PACK
    - FURNITURE
```

Évite un unique booléen debug qui spam tout.

---

# 54. Version bridge : sécurité de compatibilité

Au lieu de sélectionner silencieusement le bridge “le plus proche”, AAEngine doit échouer clairement si la version est inconnue et que le fallback n’est pas sûr.

```text
Unsupported Minecraft internals version
Detected: X
Supported: [...]
```

Un mode expérimental peut être opt-in :

```yaml
version_bridge:
  allow_unsafe_fallback: false
```

---

# 55. Compatibilité des données après update

AAEngine doit distinguer :

```text
engine version
config schema version
item schema version
pack cache version
world furniture schema version
```

Une mise à jour du plugin ne doit pas automatiquement impliquer une migration destructrice du monde.

---

# 56. Roadmap

## Phase 0 - Specification

- architecture ;
- formats ;
- API ;
- tests attendus ;
- boundaries clean-room.

## Phase 1 - Core

- bootstrap Paper ;
- config typée ;
- scheduler ;
- registry snapshots ;
- command core ;
- diagnostics.

## Phase 2 - Items

- item parser ;
- PDC ID ;
- ItemStack creation ;
- update/migration ;
- external registration API.

## Phase 3 - Resource pack

- graph compiler ;
- item models ;
- textures ;
- fonts ;
- sounds ;
- validation ;
- incremental cache.

## Phase 4 - Blocks

- backend abstraction ;
- placement/removal ;
- drops ;
- sounds ;
- mining ;
- protections.

## Phase 5 - Furniture

- ItemDisplay base ;
- hitboxes ;
- seats ;
- lights ;
- storage ;
- state ;
- culling.

## Phase 6 - Recipes

- codecs ;
- vanilla types ;
- custom anvil/brewing ;
- reload.

## Phase 7 - Version bridges

- packets ;
- furniture optimisations ;
- creative inventory ;
- special block behavior.

## Phase 8 - Integrations

- WorldGuard ;
- WorldEdit ;
- PlaceholderAPI ;
- ModelEngine ;
- convertisseur de configuration (section 41).

---

# 57. Priorités de sécurité avant release

Checklist bloquante :

```text
[ ] URL allow/deny policy
[ ] SSRF protection
[ ] download size limits
[ ] redirect validation
[ ] zip-slip prevention
[ ] zip-bomb limits
[ ] secrets externalisés
[ ] command mechanic sanitization
[ ] PDC schema version
[ ] packet handler cleanup
[ ] safe async/thread boundaries
[ ] self-host path allowlist
[ ] diagnostics secret redaction
[ ] config path sandbox
[ ] external plugin registrations auto-cleanup
```

---

# 58. Priorités performances avant release

```text
[ ] immutable registry snapshots
[ ] atomic reload
[ ] incremental pack compilation
[ ] pack stage cache
[ ] chunk furniture index
[ ] entity-id lookup map
[ ] no full-world entity scans
[ ] pack compression async
[ ] network calls async
[ ] no heavy work in Netty
[ ] cached ItemStack templates
[ ] debounce pack rebuilds
[ ] viewer culling budget
```

---

# 59. Points de conception ouverts

Points à trancher pendant l’implémentation. Chacun se décide à partir du format vanilla (notes de version officielles, wiki) et d’essais sur un serveur Paper 26.2, puis se consigne dans `docs/` avec le résultat des essais.

1. **Attribution des modèles d’items** : `item_model` comme mécanisme principal (section 8) ; décider si `custom_model_data` sert en complément et comment les identifiants éventuels sont alloués et persistés pour rester stables entre reloads et builds.
2. **États de bloc porteurs** : quels états de note block, tripwire et chorus plant sont réservés aux blocs custom, comment les allouer de façon stable, et comment gérer les mises à jour de voisinage vanilla (essais en jeu).
3. **Représentation des meubles** : entités `ItemDisplay` via l’API Paper, ou envoi de paquets ; décision sur la base d’un coût serveur mesuré.
4. **Persistance des meubles** : données dans le PDC de l’entité, index par chunk reconstruit au chargement, version de schéma (sections 39 et 55).
5. **Ordre des étapes du pack** : ordre du DAG (section 13), points de fusion, priorité entre les assets d’AAEngine et les packs externes.
6. **Format des mécaniques physiques** : schéma YAML de chaque mécanique de bloc et de meuble, défini au fil des phases 4 et 5.
7. **Data Components exposés** : lesquels figurent dans `components:` (section 8), valeurs par défaut et validation d’après la documentation vanilla.
8. **Migration des items** : politique de mise à jour des items existants et données runtime préservées (section 39).
9. **Drops de base des blocs** : modèle de drop et ordre de résolution avec les loot tables vanilla.
10. **Recettes de repli** : comportement quand un item custom référencé par une recette est absent.
11. **Inventaire créatif** : si la phase 7 le retient, mécanisme possible avec l’API Paper (à tester).
12. **Profils de pack** : schéma YAML du multipack, résolution des conflits entre couches (section 40).
13. **Stabilité du mapping d’obfuscation du pack** : stratégie de dérivation (hash du contenu ou table persistée) garantissant le même mapping à contenu identique (section 16).
14. **Culling des meubles** : distance, budget par tick et fréquence de mise à jour, à régler par mesure (section 12).
15. **Lits et assises** : comportement de sommeil et de repositionnement du joueur selon la version, à tester sur Paper.
16. **Datapacks** : AAEngine doit-il en générer, et comment le format de datapack est exposé par le version bridge (section 24).
17. **Politique d’intégration** : forme sérialisable stable des blocs custom pour WorldEdit (section 42) et comportement par défaut quand une intégration de protection échoue (section 43), le tout à partir de l’API publique des plugins concernés.

Aucun de ces points ne vise à reproduire le comportement d’un autre plugin : ce sont des choix d’AAEngine, documentés au fur et à mesure.
---

# 60. Définition cible d’AAEngine

AAEngine doit finir comme :

> Un moteur de contenu Paper/Folia modulaire permettant de définir des items, blocs, furniture, glyphes, sons et recettes via configuration, de compiler un resource pack de façon incrémentale, de gérer les différences de versions Minecraft via bridges isolés et d’exposer une API stable aux plugins tiers.

Principes :

```text
API petite
core modulaire
snapshots immutables
reload atomique
Folia-safe
pack compiler incrémental
sécurité réseau/fichiers stricte
bridges versionnés isolés
intégrations optionnelles
observabilité native
```

---

# 61. Arborescence GitHub finale proposée

```text
AAEngine/
├─ README.md
├─ SPECIFICATION.md
├─ SECURITY.md
├─ CONTRIBUTING.md
├─ build.gradle.kts
├─ settings.gradle.kts
├─ gradle.properties
├─ engine-api/
├─ engine-core/
├─ engine-paper/
├─ engine-items/
├─ engine-mechanics/
├─ engine-blocks/
├─ engine-furniture/
├─ engine-recipes/
├─ engine-pack/
├─ engine-fonts/
├─ engine-version-common/
├─ engine-integrations/
├─ engine-testkit/
├─ docs/
│  ├─ architecture.md
│  ├─ security.md
│  ├─ performance.md
│  ├─ configuration.md
│  ├─ pack-pipeline.md
│  └─ compatibility.md
└─ .github/
   ├─ workflows/
   └─ ISSUE_TEMPLATE/
```

---

# 62. Convention clean-room du repository

À ajouter dans le README :

```text
AAEngine is an independent implementation based on public sources:
the Minecraft resource pack format and data components, the Paper API,
the public documentation of existing plugins, and runtime tests on a Paper server.
The repository must not contain copied or decompiled proprietary source code,
nor anything taken from the inside of a third-party binary.
```

Cette convention applique la section 1 :

- aucun élément tiré de code décompilé ou de l’intérieur d’un binaire tiers (noms de classes ou de paquets, structures internes, protocoles, algorithmes) ;
- AAEngine n’embarque aucune classe dans le paquet d’un autre plugin et ne déclare aucun `provides` au nom d’un autre plugin (voir `docs/compatibility.md`) ;
- le code d’AAEngine utilise sa propre architecture et son propre nommage ;
- les sources de chaque décision de conception doivent pouvoir être citées parmi celles de la section 1.
---

# 63. Prochaine étape technique recommandée

Ordre optimal :

```text
1. Créer repository + Gradle multi-module
2. Implémenter engine-api
3. Implémenter EngineSnapshot / reload transactionnel
4. Implémenter config codecs
5. Implémenter ItemRegistry
6. Implémenter Pack DAG + cache
7. Ajouter blocks
8. Ajouter furniture
9. Ajouter recipes
10. Ajouter bridges NMS
```

Le piège serait de commencer directement par les furniture ou les packets NMS. Le registre, le modèle de données et le système de reload doivent être stabilisés avant.

---

# 64. Conclusion

AAEngine couvre un périmètre large : pack de ressources, mécaniques physiques du contenu, abstraction des versions de Minecraft. Ce périmètre se tient par des modules isolés et une API stable.

AAEngine repose sur :

- un registre de contenu ;
- des mécaniques physiques extensibles (bloc, meuble) ;
- des abstractions pour les blocs custom et les meubles ;
- un compilateur de resource pack ;
- des bridges de versions ;
- une API externe ;
- le support Folia.

Et il vise :

- l’isolation des modules ;
- la sécurité ;
- le reload atomique ;
- la testabilité ;
- la compilation incrémentale ;
- la gestion des secrets ;
- l’observabilité ;
- le cache des meubles ;
- la maintenance des bridges de versions ;
- la séparation parsing/runtime.

**AAEngine doit être construit comme une plateforme, pas comme un bloc monolithique.**
