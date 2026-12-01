package io.github.arthurcoode.arena.api.rating;

import io.github.arthurcoode.arena.api.auth.ArenaUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Só o próprio rating: ranking público está fora do escopo (seção 18). */
@RestController
public class RatingController {

    private final RatingService ratings;

    public RatingController(RatingService ratings) {
        this.ratings = ratings;
    }

    @GetMapping("/api/me/ratings")
    public List<RatingService.RatingView> mine(@AuthenticationPrincipal ArenaUser user) {
        return ratings.of(user.id());
    }
}
