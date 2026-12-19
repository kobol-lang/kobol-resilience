package org.kobol_lang.resilience;

/** One guarded unit of work. Implementations may throw a checked exception. */
@FunctionalInterface
public interface ResilientCall<T> {
    T call() throws Exception;
}
