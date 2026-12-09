package tech.illuin.wombat.engine.term.persistence;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import tech.illuin.wombat.core.term.MetadataValue;
import tech.illuin.wombat.core.term.TermEntry;
import tech.illuin.wombat.core.term.Vocabulary;
import tech.illuin.wombat.engine.term.TermFormat;
import tech.illuin.wombat.persistence.backend.api.repository.Repository;

import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The wombat terms and the links a reconciliation run writes, its log, and the lock replicas claim before one.
 */
@ApplicationScoped
public class TermLinkRepository extends Repository<TermLinkEntity, TermEntity.Key>
{
    private final ObjectMapper mapper;

    /** What the rules place, as {@code term_links.matcher} says */
    public static final String RULES = "rules";

    /** A link the rules placed and no longer place, kept so that its term keeps a head (D22) */
    public static final String KEPT = "kept";

    private static final TypeReference<Map<String, MetadataValue>> METADATA = new TypeReference<>() {};

    @Inject
    public TermLinkRepository(ObjectMapper mapper)
    {
        super(TermLinkEntity.class);
        this.mapper = mapper;
    }

    public TermLinkRepository()
    {
        this(null);
    }

    /**
     * @return the link of {@code term}, empty when it has none
     */
    @Transactional
    public Optional<TermLinkEntity> link(TermFormat format, String term)
    {
        return Optional.ofNullable(this.entityManager.find(TermLinkEntity.class, new TermEntity.Key(format.format(), term)));
    }

    /**
     * @return the links to {@code head}, by term
     */
    @Transactional
    public List<TermLinkEntity> members(TermFormat format, String head)
    {
        return this.getEntityManager()
            .createQuery("FROM TermLinkEntity l WHERE l.format = :format AND l.head = :head ORDER BY l.term", TermLinkEntity.class)
            .setParameter("format", format.format())
            .setParameter("head", head)
            .getResultList();
    }

    /**
     * @return the wombat term a retired one is followed to, empty when it isn't retired
     */
    @Transactional
    public Optional<String> successor(TermFormat format, String term)
    {
        return Optional.ofNullable(this.entityManager.find(TermEntity.class, new TermEntity.Key(format.format(), term))).map(entity -> entity.successor);
    }

    /**
     * Claims the run for {@code owner} until {@code until}, unless another holds it.
     *
     * @return whether {@code owner} holds it
     */
    @Transactional
    public boolean claim(String owner, Instant now, Instant until)
    {
        return this.getEntityManager()
            .createQuery("UPDATE TermReconciliationLockEntity l SET l.owner = :owner, l.lockedUntil = :until WHERE l.id = 1 AND (l.lockedUntil IS NULL OR l.lockedUntil < :now OR l.owner = :owner)")
            .setParameter("owner", owner)
            .setParameter("until", until)
            .setParameter("now", now)
            .executeUpdate() == 1;
    }

    @Transactional
    public void release(String owner)
    {
        this.getEntityManager()
            .createQuery("UPDATE TermReconciliationLockEntity l SET l.owner = NULL, l.lockedUntil = NULL WHERE l.id = 1 AND l.owner = :owner")
            .setParameter("owner", owner)
            .executeUpdate();
    }

    /**
     * Writes what a run made of one format: its wombat terms, listed, and the ones it no longer produces retired to the
     * anchor holding most of their terms (D17); its links, those kept as they were keeping when they were placed (C7).
     * A term the run places nowhere keeps the link the rules last placed, and that link keeps its wombat term (D22).
     *
     * @param anchors the wombat terms, with their aggregated metadata (D19)
     * @param links   every link the rules place, wombat terms' own included
     * @return what changed
     */
    @Transactional
    public Applied apply(TermFormat format, List<TermEntry> anchors, List<LinkRow> links, Instant now)
    {
        Map<String, TermLinkEntity> existing = this.getEntityManager()
            .createQuery("FROM TermLinkEntity l WHERE l.format = :format", TermLinkEntity.class)
            .setParameter("format", format.format())
            .getResultStream()
            .collect(Collectors.toMap(link -> link.term, Function.identity()));
        Map<String, LinkRow> wanted = links.stream().collect(Collectors.toMap(LinkRow::term, Function.identity(), (first, other) -> first));
        Map<String, TermEntity> known = this.getEntityManager()
            .createQuery("FROM TermEntity t WHERE t.format = :format AND t.vocabulary = :wombat", TermEntity.class)
            .setParameter("format", format.format())
            .setParameter("wombat", Vocabulary.WOMBAT.prefix())
            .getResultStream()
            .collect(Collectors.toMap(entity -> entity.term, Function.identity()));
        Set<String> produced = anchors.stream().map(anchor -> anchor.term().value()).collect(Collectors.toSet());
        Set<String> kept = kept(produced, known, existing, wanted);
        long retired = this.writeAnchors(format, anchors, known, produced, kept, existing, wanted, now);

        long added = 0;
        long moved = 0;
        for (LinkRow link : wanted.values())
        {
            TermLinkEntity entity = existing.get(link.term());
            boolean unchanged = entity != null && entity.head.equals(link.head()) && entity.kind.equals(link.kind()) && Objects.equals(entity.relation, link.relation());
            if (unchanged)
            {
                /* kept as it was: it keeps when it was placed */
                entity.matcher = RULES;
                entity.reason = link.reason();
                continue;
            }
            if (entity == null)
            {
                entity = new TermLinkEntity();
                entity.format = format.format();
                entity.term = link.term();
                added++;
            }
            else
                moved++;
            entity.head = link.head();
            entity.kind = link.kind();
            entity.relation = link.relation();
            entity.matcher = RULES;
            entity.reason = link.reason();
            entity.linkedAt = now;
            if (!this.entityManager.contains(entity))
                this.entityManager.persist(entity);
        }
        long unplaced = 0;
        for (TermLinkEntity entity : existing.values())
        {
            if (wanted.containsKey(entity.term))
                continue;
            if (known.containsKey(entity.term) && !kept.contains(entity.term))
            {
                /* a wombat term the run produces has the links it places, and a retired one none */
                this.entityManager.remove(entity);
                continue;
            }
            if (entity.matcher.equals(RULES))
            {
                entity.matcher = KEPT;
                unplaced++;
            }
        }
        return new Applied(added, moved, unplaced, retired);
    }

    /* the wombat terms listed as the run produced them; the others retired with a successor, unless a kept link names them */
    private long writeAnchors(
        TermFormat format,
        List<TermEntry> anchors,
        Map<String, TermEntity> known,
        Set<String> produced,
        Set<String> kept,
        Map<String, TermLinkEntity> existing,
        Map<String, LinkRow> wanted,
        Instant now
    ) {
        for (TermEntry anchor : anchors)
        {
            String term = anchor.term().value();
            TermEntity entity = known.get(term);
            boolean added = entity == null;
            if (added)
            {
                entity = new TermEntity();
                entity.format = format.format();
                entity.term = term;
                entity.firstListedAt = now;
            }
            entity.vocabulary = Vocabulary.WOMBAT.prefix();
            entity.key = anchor.term().key();
            entity.name = anchor.name();
            entity.metadata = this.write(anchor.metadata());
            entity.listedAt = null;
            /* a key a run produces again is live again */
            entity.unlistedAt = null;
            entity.successor = null;
            if (added)
                this.entityManager.persist(entity);
        }

        long retired = 0;
        for (TermEntity entity : known.values())
        {
            if (produced.contains(entity.term) || kept.contains(entity.term) || entity.unlistedAt != null)
                continue;
            entity.unlistedAt = now;
            entity.successor = successor(entity.term, existing, wanted);
            if (entity.successor == null)
                continue;
            /* wombat terms retired to this one follow it to its successor, so that resolution takes one step */
            this.getEntityManager()
                .createQuery("UPDATE TermEntity t SET t.successor = :successor WHERE t.format = :format AND t.successor = :retired")
                .setParameter("successor", entity.successor)
                .setParameter("format", format.format())
                .setParameter("retired", entity.term)
                .executeUpdate();
            retired++;
        }
        return retired;
    }

    /* the wombat terms the run no longer produces that a link it keeps names, through a kept variant anchor's own link (D4) */
    private static Set<String> kept(Set<String> produced, Map<String, TermEntity> known, Map<String, TermLinkEntity> existing, Map<String, LinkRow> wanted)
    {
        List<TermLinkEntity> unplaced = existing.values().stream().filter(link -> !wanted.containsKey(link.term)).toList();
        Set<String> kept = unplaced.stream()
            .filter(link -> !known.containsKey(link.term))
            .map(link -> link.head)
            .filter(head -> !produced.contains(head))
            .collect(Collectors.toCollection(HashSet::new));
        unplaced.stream()
            .filter(link -> kept.contains(link.term))
            .map(link -> link.head)
            .filter(head -> !produced.contains(head))
            .toList()
            .forEach(kept::add);
        return kept;
    }

    /* the head now holding most of the terms the retired head held, the first alphabetically on a tie */
    private static String successor(String retired, Map<String, TermLinkEntity> existing, Map<String, LinkRow> wanted)
    {
        Map<String, Long> heads = new HashMap<>();
        votes(retired, existing, wanted, heads);
        return heads.entrySet().stream()
            .min(Map.Entry.<String, Long>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
            .map(Map.Entry::getKey)
            .orElse(null);
    }

    /* where the run placed each term linked to head, those of a variant anchor it retires too */
    private static void votes(String head, Map<String, TermLinkEntity> existing, Map<String, LinkRow> wanted, Map<String, Long> heads)
    {
        for (TermLinkEntity link : existing.values())
        {
            if (!link.head.equals(head))
                continue;
            LinkRow now = wanted.get(link.term);
            if (now != null)
                heads.merge(now.head(), 1L, Long::sum);
            else
                votes(link.term, existing, wanted, heads);
        }
    }

    private String write(Map<String, MetadataValue> metadata)
    {
        try {
            return this.mapper.writerFor(METADATA).writeValueAsString(metadata);
        }
        catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not write metadata as JSON", e);
        }
    }

    /**
     * A link a run places.
     *
     * @param term     as written
     * @param head     its wombat term, as written
     * @param kind     {@code same} or {@code variant}
     * @param relation a variant's relation, null for the same thing
     * @param reason   the rules that placed it
     */
    public record LinkRow(String term, String head, String kind, String relation, String reason) {}

    /**
     * What a run changed in one format.
     *
     * @param added   links of terms that had none
     * @param moved   links whose head, kind or relation changed
     * @param kept    links the run no longer places, kept as they were (D22)
     * @param retired wombat terms the run no longer produces, kept for a successor
     */
    public record Applied(long added, long moved, long kept, long retired)
    {
        public static final Applied NONE = new Applied(0, 0, 0, 0);

        public Applied plus(Applied other)
        {
            return new Applied(this.added + other.added, this.moved + other.moved, this.kept + other.kept, this.retired + other.retired);
        }
    }
}
