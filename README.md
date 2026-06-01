# Lab 19 – Architecture MVVM avec Room et LiveData en Android
**Cours : Programmation Mobile – Android avec Java** &nbsp;|&nbsp; **Date : Mai 2026**

---

## 1. Introduction

Dans ce laboratoire, j'ai conçu et implémenté une application de gestion de notes en appliquant l'architecture **MVVM (Model-View-ViewModel)** recommandée par Google, couplée à **Room** comme couche de persistance locale et **LiveData** pour la réactivité de l'interface.

L'objectif central était de comprendre pourquoi placer la logique directement dans une Activity rend le code fragile et difficile à maintenir, et de maîtriser la séparation des responsabilités qu'impose MVVM :

- **Entity / DAO / RoomDatabase** → couche de données persistées via SQLite
- **Repository** → point central d'accès aux données, indépendant de l'UI
- **ViewModel** → logique de présentation, survit aux changements de configuration
- **LiveData** → observation automatique et mise à jour réactive de l'interface
- **RecyclerView + Adapter** → affichage performant de la liste des notes

L'application finale permet d'ajouter des notes, de les supprimer individuellement par appui long, de toutes les supprimer via un bouton dédié, et de constater que les données persistent après fermeture complète de l'app.

---

## 2. Concepts clés abordés

### Pourquoi ne pas coder directement dans l'Activity ?
Une Activity qui contient à la fois la logique métier, l'accès à la base de données et la gestion de l'interface devient rapidement un **God Object** : difficile à lire, impossible à tester, fragile à chaque modification.

### Room — abstraction propre au-dessus de SQLite
Room génère automatiquement le code SQL à partir des annotations `@Entity`, `@Dao` et `@Database`. Il évite les erreurs de requêtes manuelles et intègre nativement le support de LiveData.

### Pourquoi les opérations Room ne doivent pas s'exécuter sur le thread principal ?
Room bloque délibérément toute opération d'écriture sur le thread UI. Si une insertion ou suppression est lancée sur le thread principal, Room lève une `IllegalStateException`. Le `ExecutorService` dans le Repository garantit que ces opérations s'exécutent en arrière-plan.

### ViewModel — survie aux changements de configuration
Quand l'écran tourne, Android détruit et recrée l'Activity. Sans ViewModel, toute donnée en mémoire est perdue. Le ViewModel est lié au `ViewModelStore` de l'Activity et survit à sa recréation — il n'est détruit que lorsque l'Activity est définitivement terminée.

### LiveData — observation lifecycle-aware
LiveData ne notifie ses observers que si le composant UI est en état `STARTED` ou `RESUMED`, ce qui garantit :
- Zéro crash lié à une UI détruite
- Zéro memory leak
- Mise à jour automatique du RecyclerView sans rechargement manuel

### Repository — couche anti-couplage
Sans Repository, le ViewModel dialoguerait directement avec le DAO. Le Repository centralise l'accès aux données et prépare une évolution future vers une source distante (Retrofit, API REST) sans toucher au ViewModel.

---

## 3. Environnement de travail

| Paramètre | Valeur |
|---|---|
| IDE | Android Studio |
| Langage | Java |
| SDK minimum | API 24 (Android 7.0) |
| SDK cible | API 36 |
| Room | 2.6.1 |
| Lifecycle (ViewModel + LiveData) | 2.8.7 |
| RecyclerView | 1.3.2 |
| CardView | 1.0.0 |

---

## 4. Structure du projet

```
RoomMVVMDemo/
├── app/
│   ├── src/
│   │   └── main/
│   │       ├── java/com/ensa/roommvvmdemo/
│   │       │   ├── data/
│   │       │   │   ├── local/
│   │       │   │   │   ├── Note.java               ← Entity (table SQLite)
│   │       │   │   │   ├── NoteDao.java             ← Interface d'accès aux données
│   │       │   │   │   └── NoteDatabase.java        ← Singleton RoomDatabase
│   │       │   │   └── NoteRepository.java          ← Couche intermédiaire (ExecutorService)
│   │       │   ├── ui/
│   │       │   │   ├── MainActivity.java            ← Vue principale (observe le ViewModel)
│   │       │   │   └── NoteAdapter.java             ← Adapter RecyclerView
│   │       │   └── viewmodel/
│   │       │       └── NoteViewModel.java           ← AndroidViewModel (logique de présentation)
│   │       ├── res/
│   │       │   └── layout/
│   │       │       ├── activity_main.xml            ← UI principale (champs + RecyclerView)
│   │       │       └── note_item.xml                ← Layout d'une note (CardView)
│   │       └── AndroidManifest.xml
```

---

## 5. Dépendances (app/build.gradle.kts)

```kotlin
val roomVersion = "2.6.1"
val lifecycleVersion = "2.8.7"

// Room
implementation("androidx.room:room-runtime:$roomVersion")
annotationProcessor("androidx.room:room-compiler:$roomVersion")
implementation("androidx.room:room-ktx:$roomVersion")

// Lifecycle
implementation("androidx.lifecycle:lifecycle-viewmodel:$lifecycleVersion")
implementation("androidx.lifecycle:lifecycle-livedata:$lifecycleVersion")

// UI
implementation("androidx.recyclerview:recyclerview:1.3.2")
implementation("androidx.cardview:cardview:1.0.0")
```

---

## 6. Architecture de l'application

L'application suit le pattern **MVVM** avec un flux de données unidirectionnel :

```
                        FLUX DESCENDANT (actions → base)
┌──────────────┐    ┌───────────────┐    ┌────────────────┐    ┌─────────┐    ┌──────────────┐
│ MainActivity │───▶│ NoteViewModel │───▶│ NoteRepository │───▶│ NoteDao │───▶│ Room/SQLite  │
└──────────────┘    └───────────────┘    └────────────────┘    └─────────┘    └──────────────┘
                                               │
                                       ExecutorService
                                       (thread BG)

                        FLUX REMONTANT (données → UI)
┌──────────────┐    ┌───────────────┐    ┌────────────────┐    ┌─────────┐    ┌──────────────┐
│ RecyclerView │◀───│ NoteViewModel │◀───│ NoteRepository │◀───│ NoteDao │◀───│ Room/SQLite  │
└──────────────┘    └───────────────┘    └────────────────┘    └─────────┘    └──────────────┘
   (observer)          LiveData<List<Note>>                    (auto-notifié)
```

---

## 7. Couche données — Entity, DAO, Database

### Note.java — Entity
```java
@Entity(tableName = "notes_table")
public class Note {

    @PrimaryKey(autoGenerate = true)
    private int id;
    private final String title;
    private final String description;

    public Note(String title, String description) {
        this.title = title;
        this.description = description;
    }
    // getters + setId()
}
```
`@Entity` → Room génère la table SQLite correspondante.  
`@PrimaryKey(autoGenerate = true)` → l'id est géré automatiquement à l'insertion.  
Le constructeur sans `id` est volontaire : Room l'injecte lui-même après insertion via `setId()`.

### NoteDao.java — Interface d'accès
```java
@Dao
public interface NoteDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    void insert(Note note);

    @Delete
    void delete(Note note);

    @Query("DELETE FROM notes_table")
    void deleteAllNotes();

    @Query("SELECT * FROM notes_table ORDER BY id DESC")
    LiveData<List<Note>> getAllNotes();
}
```
`getAllNotes()` retourne un `LiveData` — Room réémet automatiquement la liste à chaque modification de la table, sans rechargement manuel.

### NoteDatabase.java — Singleton
```java
@Database(entities = {Note.class}, version = 1, exportSchema = false)
public abstract class NoteDatabase extends RoomDatabase {

    private static volatile NoteDatabase instance;

    public abstract NoteDao noteDao();

    public static NoteDatabase getInstance(Context context) {
        if (instance == null) {
            synchronized (NoteDatabase.class) {
                if (instance == null) {
                    instance = Room.databaseBuilder(
                            context.getApplicationContext(),
                            NoteDatabase.class,
                            "notes_database"
                    ).fallbackToDestructiveMigration().build();
                }
            }
        }
        return instance;
    }
}
```
Pattern **Double-Checked Locking** : une seule instance de la base pour toute l'application.  
`volatile` → visibilité immédiate entre threads.  
`synchronized` → impossibilité de créer deux instances simultanément.

---

## 8. Repository — Couche intermédiaire

```java
public class NoteRepository {

    private final NoteDao noteDao;
    private final LiveData<List<Note>> allNotes;
    private final ExecutorService executor;

    public NoteRepository(Application application) {
        NoteDatabase db = NoteDatabase.getInstance(application);
        noteDao = db.noteDao();
        allNotes = noteDao.getAllNotes();
        executor = Executors.newSingleThreadExecutor(); // thread BG dédié
    }

    public void insert(Note note) {
        executor.execute(() -> noteDao.insert(note)); // hors thread principal
    }

    public void delete(Note note) {
        executor.execute(() -> noteDao.delete(note));
    }

    public void deleteAllNotes() {
        executor.execute(noteDao::deleteAllNotes);
    }

    public LiveData<List<Note>> getAllNotes() {
        return allNotes; // lecture non bloquante, Room gère en BG
    }
}
```

`newSingleThreadExecutor()` → un seul thread pour la BDD = pas de conflits d'écriture simultanée.  
`getAllNotes()` ne passe pas par l'Executor car `LiveData` est non bloquant — Room gère lui-même l'observation en arrière-plan.

---

## 9. ViewModel — Logique de présentation

```java
public class NoteViewModel extends AndroidViewModel {

    private final NoteRepository repository;
    private final LiveData<List<Note>> allNotes;

    public NoteViewModel(@NonNull Application application) {
        super(application);
        repository = new NoteRepository(application);
        allNotes = repository.getAllNotes();
    }

    public void insert(Note note)    { repository.insert(note); }
    public void delete(Note note)    { repository.delete(note); }
    public void deleteAllNotes()     { repository.deleteAllNotes(); }

    public LiveData<List<Note>> getAllNotes() { return allNotes; }
}
```

`AndroidViewModel` au lieu de `ViewModel` : nécessaire pour passer le `Application` context au Repository (requis par Room).  
Le ViewModel **ne référence jamais** l'Activity, une View ou un Context UI → pas de memory leak.

---

## 10. UI — MainActivity et NoteAdapter

### Observation du LiveData
```java
noteViewModel = new ViewModelProvider(this).get(NoteViewModel.class);

// Observer lifecycle-aware → zéro crash, zéro memory leak
noteViewModel.getAllNotes().observe(this, adapter::setNotes);
```

### Ajout d'une note
```java
private void saveNote() {
    String title = etTitle.getText().toString().trim();
    String description = etDescription.getText().toString().trim();

    if (title.isEmpty() || description.isEmpty()) {
        Toast.makeText(this, "⚠️ Remplis le titre et la description", Toast.LENGTH_SHORT).show();
        return;
    }

    noteViewModel.insert(new Note(title, description));
    etTitle.setText("");
    etDescription.setText("");
}
```

### Suppression avec confirmation
```java
private void confirmDeleteAll() {
    new AlertDialog.Builder(this)
            .setTitle("Supprimer tout")
            .setMessage("Confirmer la suppression de toutes les notes ?")
            .setPositiveButton("Supprimer", (d, w) -> noteViewModel.deleteAllNotes())
            .setNegativeButton("Annuler", null)
            .show();
}
```

---

## 11. Démonstration

La vidéo ci-dessous regroupe l'ensemble des tests réalisés dans l'ordre suivant :

1. **Insertion** — ajout de plusieurs notes via les champs titre et description
2. **Suppression unitaire** — appui long sur une note pour la supprimer
3. **Persistance** — fermeture complète de l'app puis réouverture, les notes sont toujours présentes
4. **Rotation d'écran** — la liste reste intacte après rotation grâce au ViewModel
5. **Suppression globale** — vidage complet de la liste via le bouton dédié avec confirmation

> 
https://github.com/user-attachments/assets/6ae44580-01c7-4821-8da8-10f5d6dbd69d

---

## 12. Tableau comparatif — Avec vs Sans MVVM

| Critère | Sans MVVM (Activity God Object) | Avec MVVM + Room + LiveData |
|---|---|---|
| Survie à la rotation | ❌ Données perdues | ✅ ViewModel conservé |
| Opérations BDD sur thread UI | ❌ Crash (Room bloque) | ✅ ExecutorService (thread BG) |
| Mise à jour UI automatique | ❌ Manuelle | ✅ Observer LiveData |
| Persistance locale | ❌ Perte à la fermeture | ✅ Room/SQLite |
| Testabilité | ❌ Logique mélangée à l'UI | ✅ Couches isolées |
| Évolutivité (ex: ajout API REST) | ❌ Refactoring majeur | ✅ Modifier uniquement le Repository |
| Memory leak possible | ⚠️ Risque (Context dans threads) | ✅ Non (LiveData lifecycle-aware) |
| Code propre (SRP) | ❌ Une classe fait tout | ✅ Chaque classe a une responsabilité |

---

## 13. Ce qui a été appris

- **Room** fournit une abstraction solide au-dessus de SQLite, avec génération automatique du code d'accès aux données via les annotations.
- **LiveData** permet d'observer les données en respectant le cycle de vie du composant UI, éliminant les crashes et les memory leaks.
- **ViewModel** préserve l'état de l'écran à travers les changements de configuration et encapsule proprement la logique de présentation.
- **Repository** centralise l'accès aux données et découple le ViewModel de la source concrète — facilitant une future migration vers une API distante.
- **RecyclerView** affiche efficacement des listes en recyclant les vues hors écran, avec une performance bien supérieure à l'ancien `ListView`.

Sans MVVM, les Activities deviennent rapidement volumineuses, difficiles à tester et fragiles. Cette architecture est la base de tout projet Android professionnel et constitue le prérequis pour maîtriser les composants Jetpack suivants : Navigation, DataBinding, Hilt, WorkManager.

---

## 👤 Auteur

**DOSSAH Landry**  
ENSA Marrakech | GCDSTE S4  
Module : Programmation Mobile Android — Java
