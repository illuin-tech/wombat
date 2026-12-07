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
        return Optional.ofNullable(this.entityManager.find(TermRetiredKeyEntity.class, new TermEntity.Key(format.format(), term))).map(retired -> retired.successor);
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
        long retired = this.writeAnchors(format, anchors, existing, wanted, now);

        long added = 0;
        long moved = 0;
        for (LinkRow link : wanted.values())
        {
            TermLinkEntity entity = existing.get(link.term());
            boolean unchanged = entity != null && entity.head.equals(link.head()) && entity.kind.equals(link.kind()) && Objects.equals(entity.relation, link.relation());
            if (unchanged)
            {
                /* kept as it was: it keeps when it was placed */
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
        long dropped = 0;
        for (TermLinkEntity entity : existing.values())
        {
            if (!entity.matcher.equals(RULES) || wanted.containsKey(entity.term))
                continue;
            this.entityManager.remove(entity);
            dropped++;
        }
        return new Applied(added, moved, dropped, retired);
    }

    /* the wombat terms listed as the run produced them; those it no longer produces retired, a successor kept for each */
    private long writeAnchors(TermFormat format, List<TermEntry> anchors, Map<String, TermLinkEntity> existing, Map<String, LinkRow> wanted, Instant now)
    {
        Map<String, TermEntity> known = this.getEntityManager()
            .createQuery("FROM TermEntity t WHERE t.format = :format AND t.vocabulary = :wombat", TermEntity.class)
            .setParameter("format", format.format())
            .setParameter("wombat", Vocabulary.WOMBAT.prefix())
            .getResultStream()
            .collect(Collectors.toMap(entity -> entity.term, Function.identity()));
        Set<String> produced = new HashSet<>();
        for (TermEntry anchor : anchors)
        {
            String term = anchor.term().value();
            produced.add(term);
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
            entity.unlistedAt = null;
            if (added)
                this.entityManager.persist(entity);
            /* a key a run produces again is live again */
            TermRetiredKeyEntity back = this.entityManager.find(TermRetiredKeyEntity.class, new TermEntity.Key(format.format(), term));
            if (back != null)
                this.entityManager.remove(back);
        }

        long retired = 0;
        for (TermEntity entity : known.values())
        {
            if (produced.contains(entity.term) || entity.unlistedAt != null)
                continue;
            entity.unlistedAt = now;
            String successor = successor(entity.term, existing, wanted);
            if (successor == null)
                continue;
            TermRetiredKeyEntity key = new TermRetiredKeyEntity();
            key.format = format.format();
            key.term = entity.term;
            key.successor = successor;
            key.retiredAt = now;
            this.entityManager.merge(key);
            /* keys retired to this one follow it to its successor, so that resolution takes one step */
            this.getEntityManager()
                .createQuery("UPDATE TermRetiredKeyEntity r SET r.successor = :successor WHERE r.format = :format AND r.successor = :retired")
                .setParameter("successor", successor)
                .setParameter("format", format.format())
                .setParameter("retired", entity.term)
                .executeUpdate();
            retired++;
        }
        return retired;
    }

    /* the head now holding most of the terms the retired head held, the first alphabetically on a tie */
    private static String successor(String retired, Map<String, TermLinkEntity> existing, Map<String, LinkRow> wanted)
    {
        Map<String, Long> heads = new HashMap<>();
        for (TermLinkEntity link : existing.values())
        {
            LinkRow now = link.head.equals(retired) ? wanted.get(link.term) : null;
            if (now != null)
                heads.merge(now.head(), 1L, Long::sum);
        }
        return heads.entrySet().stream()
            .min(Map.Entry.<String, Long>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
            .map(Map.Entry::getKey)
            .orElse(null);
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
     * @param dropped links the run no longer places
     * @param retired wombat terms the run no longer produces, kept for a successor
     */
    public record Applied(long added, long moved, long dropped, long retired)
    {
        public static final Applied NONE = new Applied(0, 0, 0, 0);

        public Applied plus(Applied other)
        {
            return new Applied(this.added + other.added, this.moved + other.moved, this.dropped + other.dropped, this.retired + other.retired);
        }
    }
}
