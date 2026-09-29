package za.co.screenwise.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import za.co.screenwise.core.data.BenignVocabulary;
import za.co.screenwise.core.data.LexiconEntry;
import za.co.screenwise.core.data.RestrictedName;
import za.co.screenwise.core.data.VocabularyKind;
import za.co.screenwise.core.engine.EvidenceRef;
import za.co.screenwise.core.engine.ReasonCode;
import za.co.screenwise.core.engine.ScreeningRequest;
import za.co.screenwise.core.engine.ScreeningResult;
import za.co.screenwise.core.engine.Signal;
import za.co.screenwise.core.engine.SignalSource;
import za.co.screenwise.core.engine.TextType;
import za.co.screenwise.core.engine.Verdict;
import za.co.screenwise.core.engine.Versions;
import za.co.screenwise.core.match.LexiconMatcher;
import za.co.screenwise.core.normalise.NormalisedText;
import za.co.screenwise.core.policy.PolicyProfile;
import za.co.screenwise.core.policy.Uncertainty;
import za.co.screenwise.core.taxonomy.Category;
import za.co.screenwise.core.taxonomy.Severity;
import za.co.screenwise.core.testsupport.ExampleData;
import za.co.screenwise.core.testsupport.SyntheticTokens;

class ScreeningEngineTest {

    private static final String TEXT = "zzbadword society";

    private static ScreeningRequest request(String text) {
        return new ScreeningRequest(text, TextType.GROUP_NAME, "default");
    }

    private static ScreeningRequest claiming(String text, String... ids) {
        return new ScreeningRequest(text, TextType.GROUP_NAME, Optional.empty(), "owners", Set.of(ids));
    }

    private static BenignVocabulary vocabulary(String... tokens) {
        return new BenignVocabulary(VocabularyKind.WORD, List.of("en"), "synthetic", "n/a", List.of(tokens));
    }

    /** Blocks {@link #TEXT}: the lexicon has the term. */
    private static EngineSnapshot blocking(long version) {
        return new SnapshotBuilder(version)
                .lexicon(List.of(SyntheticTokens.badword()))
                .vocabularies(List.of(vocabulary("society")))
                .build();
    }

    /** Allows {@link #TEXT}: no lexicon, and every word is known. */
    private static EngineSnapshot allowing(long version) {
        return new SnapshotBuilder(version)
                .vocabularies(List.of(vocabulary("society", SyntheticTokens.BADWORD)))
                .build();
    }

    @Test
    void theExampleUniversalTermBlocksAndItsNearMissOnABenignWordReviewsUnderEveryBuiltInProfile() {
        // The example vocabulary lists the universal term and a word one edit from it (T-048).
        EngineSnapshot snapshot =
                ExampleData.snapshotBuilder(1).profiles(PolicyProfile.builtIn()).build();
        ScreeningEngine engine = new ScreeningEngine(snapshot);
        for (PolicyProfile profile : PolicyProfile.builtIn()) {
            ScreeningResult exact = engine.screen(
                    new ScreeningRequest(SyntheticTokens.EVERYWHERE + " club", TextType.GROUP_NAME, profile.name()));
            ScreeningResult nearMiss = engine.screen(new ScreeningRequest(
                    SyntheticTokens.EVERYWHERE_NEAR_MISS + " club", TextType.GROUP_NAME, profile.name()));
            ScreeningResult unlisted =
                    engine.screen(new ScreeningRequest("zzeverywhera club", TextType.GROUP_NAME, profile.name()));

            assertThat(exact.verdict()).as(profile.name()).isEqualTo(Verdict.BLOCK);
            assertThat(exact.reasonCodes()).as(profile.name()).containsExactly(ReasonCode.LEXICON_SEVERE);
            assertThat(nearMiss.verdict()).as(profile.name()).isEqualTo(Verdict.REVIEW);
            assertThat(nearMiss.reasonCodes()).as(profile.name()).containsExactly(ReasonCode.LEXICON_NEAR_MISS);
            assertThat(nearMiss.signals())
                    .extracting(Signal::source)
                    .containsExactly(SignalSource.LEXICON_FUZZY_BENIGN);
            assertThat(unlisted.verdict()).as(profile.name()).isEqualTo(Verdict.BLOCK);
            assertThat(unlisted.reasonCodes()).as(profile.name()).containsExactly(ReasonCode.LEXICON_SEVERE);
        }
    }

    /**
     * Design 5.2, *The locale hint*: no effect in Phase 1. Terms of one language, of two, a universal
     * term and its near miss, a derived and a fuzzy hit, under a hint naming each entry's language,
     * another language, an undetermined one and none.
     */
    @Test
    void theLocaleHintChangesNoResult() {
        ScreeningEngine engine = new ScreeningEngine(
                ExampleData.snapshotBuilder(1).profiles(PolicyProfile.builtIn()).build());
        List<String> texts = List.of(
                "zzbadword club",
                "zzmild society",
                "abazzrootini club",
                "zzmark stokvel",
                "zzslurlongtirm runners",
                SyntheticTokens.EVERYWHERE + " club",
                SyntheticTokens.EVERYWHERE_NEAR_MISS + " club",
                "riverbank runners club");
        List<Locale> hints = Stream.of("en", "af", "zu", "xh", "fr", "und", "en-ZA")
                .map(Locale::forLanguageTag)
                .toList();
        for (String text : texts) {
            for (PolicyProfile profile : PolicyProfile.builtIn()) {
                ScreeningResult unhinted =
                        engine.screen(new ScreeningRequest(text, TextType.GROUP_NAME, profile.name()));
                for (Locale hint : hints) {
                    assertThat(engine.screen(
                                    new ScreeningRequest(text, TextType.GROUP_NAME, Optional.of(hint), profile.name())))
                            .as("%s under %s", hint, profile.name())
                            .isEqualTo(unhinted);
                }
            }
        }
    }

    /**
     * The fixture evasions of T-020 to T-023, each the whole input as the matcher tests use them
     * (a name spaced out is caught only as the whole input, design 5.1), each through every stage
     * and blocked by the rule its entry calls for.
     */
    @Test
    void everySyntheticEvasionBlocksThroughTheWholeEngine() {
        ScreeningEngine engine = new ScreeningEngine(new SnapshotBuilder(1)
                .lexicon(List.of(SyntheticTokens.badword(), SyntheticTokens.slur()))
                .restrictedNames(List.of(SyntheticTokens.brand()))
                .build());
        Map<ReasonCode, List<String>> evasions = Map.of(
                ReasonCode.CATEGORY_THRESHOLD, SyntheticTokens.BADWORD_OBFUSCATIONS,
                ReasonCode.LEXICON_SEVERE, SyntheticTokens.SLUR_OBFUSCATIONS,
                ReasonCode.RESTRICTED_NAME, SyntheticTokens.BRAND_OBFUSCATIONS);

        evasions.forEach((code, spellings) -> {
            for (int i = 0; i < spellings.size(); i++) {
                ScreeningResult result = engine.screen(request(spellings.get(i)));
                assertThat(result.verdict()).as("%s evasion %d", code, i).isEqualTo(Verdict.BLOCK);
                assertThat(result.reasonCodes()).as("%s evasion %d", code, i).containsExactly(code);
            }
        });
    }

    /**
     * A row that skipped the loader (the database's, say) can hold a spelling that normalises to
     * nothing. The build fails naming the component, the entry and the field, never the spelling.
     */
    @Test
    void aSpellingThatNormalisesToNothingFailsTheBuildByComponentEntryAndField() {
        LexiconEntry badword = SyntheticTokens.badword();
        LexiconEntry withEmptyVariant = new LexiconEntry(
                badword.id(),
                badword.term(),
                List.of("zzbadwerd", "\u200B"),
                badword.languages(),
                badword.category(),
                badword.targetGroup(),
                badword.severity(),
                badword.matchMode(),
                badword.fuzzyTolerance(),
                List.of(),
                badword.status(),
                badword.provenance(),
                badword.notes());
        RestrictedName brand = SyntheticTokens.brand();
        RestrictedName withEmptyException = new RestrictedName(
                brand.id(),
                brand.name(),
                brand.aliases(),
                brand.listType(),
                brand.matchRule(),
                brand.qualifiers(),
                List.of("\u200D\u200B"),
                brand.legalBasis(),
                brand.owner(),
                brand.reviewDate(),
                brand.status());

        assertThatThrownBy(() -> new SnapshotBuilder(1)
                        .lexicon(List.of(withEmptyVariant))
                        .build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("lexicon: variant 2 of entry LEX-zz-0001 normalises to nothing");
        assertThatThrownBy(() -> new SnapshotBuilder(1)
                        .restrictedNames(List.of(withEmptyException))
                        .build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("restricted names: exception 1 of entry RN-0001 normalises to nothing");
    }

    @Test
    void resultsCarryTheVersionsAndPrimaryTextOfTheSnapshotThatAnswered() {
        ScreeningResult result = new ScreeningEngine(blocking(7)).screen(request("ZZBADWORD Society"));

        assertThat(result.verdict()).isEqualTo(Verdict.BLOCK);
        assertThat(result.reasonCodes()).containsExactly(ReasonCode.CATEGORY_THRESHOLD);
        assertThat(result.versions()).isEqualTo(new Versions(7, "none", 1));
        assertThat(result.normalisedText()).isEqualTo("zzbadword society");
    }

    @Test
    void anOccurrenceFoundInSeveralCandidatesGivesOneSignalPerSpan() {
        // "zzb4dword zzbadword": the second occurrence is in the primary candidate and the folded one,
        // the first in the folded one only.
        ScreeningResult result = new ScreeningEngine(blocking(1)).screen(request("zzb4dword zzbadword"));

        assertThat(result.signals())
                .containsExactly(
                        new Signal(
                                SignalSource.LEXICON,
                                Category.PROFANITY,
                                Severity.HIGH,
                                LexiconMatcher.DERIVED_SCORE,
                                new EvidenceRef("LEX-zz-0001", 0, 9)),
                        new Signal(
                                SignalSource.LEXICON,
                                Category.PROFANITY,
                                Severity.HIGH,
                                1.0,
                                new EvidenceRef("LEX-zz-0001", 10, 19)));
    }

    @Test
    void restrictedNamesAreMatchedOnEveryCandidateAndExceptionsCancelThem() {
        EngineSnapshot snapshot = ExampleData.snapshot(1);

        ScreeningResult obfuscated = snapshot.screen(request("zzbr4nd supporters"));
        assertThat(obfuscated.verdict()).isEqualTo(Verdict.BLOCK);
        assertThat(obfuscated.reasonCodes()).containsExactly(ReasonCode.RESTRICTED_NAME);
        assertThat(obfuscated.confidence()).isEqualTo(1.0);
        assertThat(snapshot.screen(request("zzbrand fan club")).reasonCodes())
                .doesNotContain(ReasonCode.RESTRICTED_NAME);
        assertThat(snapshot.screen(request("zzbrandy club")).reasonCodes()).doesNotContain(ReasonCode.RESTRICTED_NAME);
    }

    @Test
    void aVerifiedOwnerClaimSkipsOnlyTheNamedEntryAndKeepsItsSignal() {
        PolicyProfile base = PolicyProfile.defaultProfile();
        PolicyProfile owners =
                new PolicyProfile("owners", 1, base.rules(), base.uncertainty(), Set.of("RN-0001", "RN-0002"));
        EngineSnapshot snapshot =
                ExampleData.snapshotBuilder(1).profiles(List.of(owners)).build();
        Signal brand = new Signal(
                SignalSource.RESTRICTED_NAME,
                Category.RESTRICTED_NAME,
                Severity.SEVERE,
                1.0,
                new EvidenceRef("RN-0001", 0, 7));

        ScreeningResult skipped = snapshot.screen(claiming("zzbrand", "RN-0001"));
        assertThat(skipped.reasonCodes()).doesNotContain(ReasonCode.RESTRICTED_NAME);
        assertThat(skipped.signals()).contains(brand);
        assertThat(skipped.claimedRestrictedNames()).containsExactly(brand.evidence());

        ScreeningResult other = snapshot.screen(claiming("zzbrand zzagency official", "RN-0001"));
        assertThat(other.verdict()).isEqualTo(Verdict.BLOCK);
        assertThat(other.reasonCodes()).contains(ReasonCode.RESTRICTED_NAME);
        assertThat(other.signals()).contains(brand);
        assertThat(other.claimedRestrictedNames()).containsExactly(brand.evidence());

        ScreeningResult unclaimed = snapshot.screen(new ScreeningRequest("zzbrand", TextType.GROUP_NAME, "owners"));
        assertThat(unclaimed.reasonCodes()).contains(ReasonCode.RESTRICTED_NAME);
        assertThat(unclaimed.claimedRestrictedNames()).isEmpty();
    }

    @Test
    void aClaimTheProfileDoesNotPermitStillBlocks() {
        ScreeningResult result = ExampleData.snapshot(1)
                .screen(new ScreeningRequest(
                        "zzbrand", TextType.GROUP_NAME, Optional.empty(), "default", Set.of("RN-0001")));

        assertThat(result.verdict()).isEqualTo(Verdict.BLOCK);
        assertThat(result.reasonCodes()).contains(ReasonCode.RESTRICTED_NAME);
        assertThat(result.claimedRestrictedNames()).isEmpty();
    }

    @Test
    void modelAndSimilaritySignalsReachThePolicyAndTheModelVersionIsRecorded() {
        Signal modelSignal =
                new Signal(SignalSource.MODEL, Category.INSULT, Severity.MEDIUM, 0.8, new EvidenceRef("model-test"));
        Signal similar = new Signal(
                SignalSource.SIMILARITY, Category.PROFANITY, Severity.LOW, 0.9, new EvidenceRef("exemplar-1"));
        List<List<NormalisedText>> seen = new ArrayList<>();
        ModelScorer model = new ModelScorer() {
            @Override
            public String version() {
                return "model-test-1";
            }

            @Override
            public List<Signal> score(List<NormalisedText> candidates) {
                seen.add(candidates);
                return List.of(modelSignal);
            }
        };
        EngineSnapshot snapshot = new SnapshotBuilder(1)
                .model(model)
                .similarity(candidates -> List.of(similar))
                .build();

        ScreeningResult result = snapshot.screen(request("zzb4d"));

        assertThat(result.signals()).containsExactly(modelSignal, similar);
        assertThat(result.versions().model()).isEqualTo("model-test-1");
        assertThat(seen)
                .singleElement()
                .satisfies(candidates ->
                        assertThat(candidates).extracting(NormalisedText::text).containsExactly("zzb4d", "zzbad"));
    }

    @Test
    void theRequestChoosesTheProfileAndItsVersion() {
        PolicyProfile base = PolicyProfile.lenientProfile();
        PolicyProfile lenient =
                new PolicyProfile("lenient", 3, base.rules(), new Uncertainty(0.0, 0.9), base.verifiedOwners());
        EngineSnapshot snapshot = new SnapshotBuilder(1)
                .profiles(List.of(PolicyProfile.defaultProfile(), lenient))
                .build();

        ScreeningResult result = snapshot.screen(new ScreeningRequest("qwxv", TextType.GROUP_NAME, "lenient"));

        assertThat(result.verdict()).isEqualTo(Verdict.ALLOW);
        assertThat(result.versions().policy()).isEqualTo(3);
        assertThat(snapshot.screen(request("qwxv")).verdict()).isEqualTo(Verdict.REVIEW);
    }

    @Test
    void anUnknownProfileIsRejectedByName() {
        ScreeningEngine engine = new ScreeningEngine(new SnapshotBuilder(1).build());

        assertThatThrownBy(() -> engine.screen(new ScreeningRequest("zz", TextType.GROUP_NAME, "strict")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("unknown policy profile strict");
    }

    @Test
    void swapReturnsThePreviousSnapshotAndLaterRequestsUseTheNewOne() {
        EngineSnapshot first = blocking(1);
        EngineSnapshot second = allowing(2);
        ScreeningEngine engine = new ScreeningEngine(first);

        assertThat(engine.swap(second)).isSameAs(first);
        assertThat(engine.current()).isSameAs(second);
        assertThat(engine.screen(request(TEXT)).verdict()).isEqualTo(Verdict.ALLOW);
    }

    @Test
    void snapshotsValidateWhatTheyAreBuiltFrom() {
        PolicyProfile profile = PolicyProfile.defaultProfile();
        EngineSnapshot valid = new SnapshotBuilder(1).build();

        assertThatThrownBy(() -> new SnapshotBuilder(0).build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("lexicon version must be at least 1");
        assertThatThrownBy(() -> new SnapshotBuilder(1).profiles(List.of()).build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("a snapshot needs at least one policy profile");
        assertThatThrownBy(() -> new SnapshotBuilder(1)
                        .profiles(List.of(profile, profile))
                        .build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("two policy profiles are named default");
        assertThatThrownBy(() -> new EngineSnapshot(
                        valid.normaliser(),
                        valid.lexicon(),
                        valid.restrictedNames(),
                        valid.vocabulary(),
                        Map.of("strict", profile),
                        1,
                        ModelScorer.NONE,
                        ExemplarSimilarity.NONE))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("policy profile default is filed as strict");
    }

    /**
     * Screening threads run while another thread swaps between two snapshots whose answers differ.
     * Every result must pair one snapshot's versions with that snapshot's verdict, and both
     * snapshots must have answered, or the test proved nothing.
     */
    @Test
    void theBuilderCapsTheCandidatesTheSnapshotNormalises() {
        ScreeningRequest obfuscated = request("zzb4dw0rd society");

        assertThat(new ScreeningEngine(blocking(1)).screen(obfuscated).verdict())
                .isEqualTo(Verdict.BLOCK);
        EngineSnapshot primaryOnly = new SnapshotBuilder(1)
                .maxCandidates(1)
                .lexicon(List.of(SyntheticTokens.badword()))
                .vocabularies(List.of(vocabulary("society")))
                .build();
        assertThat(new ScreeningEngine(primaryOnly).screen(obfuscated).verdict())
                .isNotEqualTo(Verdict.BLOCK);
        assertThatThrownBy(() -> new SnapshotBuilder(1).maxCandidates(0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void everyResultComesWhollyFromOneSnapshotWhileSnapshotsSwap() throws Exception {
        EngineSnapshot blocking = blocking(1);
        EngineSnapshot allowing = allowing(2);
        Map<Versions, Verdict> expected = Map.of(
                new Versions(1, "none", 1), Verdict.BLOCK,
                new Versions(2, "none", 1), Verdict.ALLOW);
        ScreeningEngine engine = new ScreeningEngine(blocking);
        int screeners = 4;
        int minimumPerScreener = 20_000;
        Set<Versions> seen = ConcurrentHashMap.newKeySet();
        List<String> problems = new ArrayList<>();
        AtomicBoolean done = new AtomicBoolean();
        CountDownLatch start = new CountDownLatch(1);

        try (ExecutorService pool = Executors.newFixedThreadPool(screeners + 1)) {
            Future<Integer> swapper = pool.submit(() -> {
                start.await();
                int swaps = 0;
                while (!done.get()) {
                    engine.swap(swaps % 2 == 0 ? allowing : blocking);
                    swaps++;
                    Thread.onSpinWait();
                }
                return swaps;
            });
            List<Future<List<String>>> workers = new ArrayList<>();
            for (int w = 0; w < screeners; w++) {
                workers.add(pool.submit(() -> {
                    List<String> mine = new ArrayList<>();
                    Set<Versions> mineSeen = new HashSet<>();
                    start.await();
                    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
                    for (int i = 0;
                            (i < minimumPerScreener || mineSeen.size() < 2) && System.nanoTime() < deadline;
                            i++) {
                        ScreeningResult result = engine.screen(request(TEXT));
                        mineSeen.add(result.versions());
                        if (expected.get(result.versions()) != result.verdict()) {
                            mine.add(result.versions() + " answered " + result.verdict());
                        }
                    }
                    seen.addAll(mineSeen);
                    return mine;
                }));
            }
            start.countDown();
            try {
                for (Future<List<String>> worker : workers) {
                    problems.addAll(worker.get(30, TimeUnit.SECONDS));
                }
            } finally {
                // Stop the swapper even when a worker fails, or closing the pool would wait forever.
                done.set(true);
            }
            assertThat(swapper.get(30, TimeUnit.SECONDS)).isPositive();
        }

        assertThat(problems).as("results mixing two snapshots").isEmpty();
        assertThat(seen).containsExactlyInAnyOrderElementsOf(expected.keySet());
    }
}
