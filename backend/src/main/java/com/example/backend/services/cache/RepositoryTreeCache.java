package com.example.backend.services.cache;

import com.example.backend.dto.TreeNodeDto;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;

/**
 * Handles all Redis caching operations for repository trees.
 *
 * Cache key format: repo:tree:{owner}:{repo}:{branch}
 * Example:          repo:tree:Yash-Singh0408:GitChat:main
 *
 * Redis is treated as a pure optimisation layer. Every operation is wrapped in
 * a try/catch so that a Redis outage never propagates to the caller — the
 * application simply falls back to fetching the tree from the GitHub API.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class RepositoryTreeCache {

    private static final String KEY_PREFIX = "repo:tree:";

    private final RedisTemplate<String, TreeNodeDto> treeRedisTemplate;

    @Value("${gitchat.cache.tree-ttl:15m}")
    private Duration treeTtl;

    // -------------------------------------------------------------------------
    // Public API
    // -------------------------------------------------------------------------

    /**
     * Look up a cached tree.
     *
     * @return the cached tree wrapped in Optional, or empty on a MISS or error.
     */
    public Optional<TreeNodeDto> get(String owner, String repo, String branch) {
        String key = buildKey(owner, repo, branch);
        try {
            TreeNodeDto cached = (TreeNodeDto) treeRedisTemplate.opsForValue().get(key);
            if (cached != null) {
                log.info("Repository tree cache HIT: {}", key);
                return Optional.of(cached);
            }
            log.info("Repository tree cache MISS: {}", key);
        } catch (Exception ex) {
            log.warn("Redis unavailable during cache GET for key '{}', falling back to GitHub API. Error: {}",
                    key, ex.getMessage());
        }
        return Optional.empty();
    }

    /**
     * Store a tree in Redis with the configured TTL.
     */
    public void put(String owner, String repo, String branch, TreeNodeDto tree) {
        String key = buildKey(owner, repo, branch);
        try {
            treeRedisTemplate.opsForValue().set(key, tree, treeTtl);
            log.info("Repository tree cached: {}", key);
        } catch (Exception ex) {
            log.warn("Redis unavailable during cache PUT for key '{}'. Tree will not be cached. Error: {}",
                    key, ex.getMessage());
        }
    }

    /**
     * Remove a cached tree entry — useful when a repository is reindexed or
     * updated so stale trees are not served.
     */
    public void evict(String owner, String repo, String branch) {
        String key = buildKey(owner, repo, branch);
        try {
            treeRedisTemplate.delete(key);
            log.info("Repository tree cache evicted: {}", key);
        } catch (Exception ex) {
            log.warn("Redis unavailable during cache EVICT for key '{}'. Error: {}", key, ex.getMessage());
        }
    }

    // -------------------------------------------------------------------------
    // Internal helpers
    // -------------------------------------------------------------------------

    private String buildKey(String owner, String repo, String branch) {
        return KEY_PREFIX + owner + ":" + repo + ":" + branch;
    }
}
