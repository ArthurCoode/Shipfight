package io.github.arthurcoode.arena.api.repo;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Contra o GitHub e o GitLab de verdade. Só roda com ARENA_NETWORK_TESTS=true: o CI não depende da internet. */
@EnabledIfEnvironmentVariable(named = "ARENA_NETWORK_TESTS", matches = "true")
class HttpRepoFetcherNetworkTest {

    private final HttpRepoFetcher fetcher = new HttpRepoFetcher();

    @Test
    void github() {
        RepoFetcher.Archive archive = fetcher.fetch(RepoRef.parse("https://github.com/ArthurCoode/Shipfight"));
        assertThat(archive.commit()).matches("[0-9a-f]{40}");
        assertThat(archive.zip().length).isGreaterThan(1000);
        assertThatThrownBy(() -> fetcher.fetch(RepoRef.parse("https://github.com/ArthurCoode/nao-existe-shipfight")))
                .extracting(e -> ((RepoFetcher.RepoException) e).code()).isEqualTo("REPO_NOT_FOUND");
    }

    @Test
    void gitlab() {
        RepoFetcher.Archive archive = fetcher.fetch(RepoRef.parse("https://gitlab.com/gitlab-org/gitlab-docs"));
        assertThat(archive.commit()).matches("[0-9a-f]{40}");
    }
}
