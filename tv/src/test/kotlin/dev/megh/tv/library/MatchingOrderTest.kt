package dev.megh.tv.library

import dev.megh.core.media.TitleGuess
import org.junit.Assert.assertEquals
import org.junit.Test

class MatchingOrderTest {
    @Test fun filmsReachFirstBatchEvenAfterThousandsOfEpisodes() {
        val episodes = (1..4000).map { TitleGuess.Episode("Show", 1, it) }
        val movies = listOf(TitleGuess.Movie("One", 2020), TitleGuess.Movie("Two", 2021))
        val order = matchingOrder(episodes + movies)
        assertEquals(listOf(movies[0], episodes[0], movies[1], episodes[1]), order.take(4))
        assertEquals(episodes.drop(2), order.drop(4))
        assertEquals(movies, matchingOrder(movies))
        assertEquals(episodes, matchingOrder(episodes))
    }
}
