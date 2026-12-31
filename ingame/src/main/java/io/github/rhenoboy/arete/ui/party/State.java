package io.github.rhenoboy.arete.ui.party;

import java.util.List;
import java.util.UUID;

/** Your friends and your party, as the service (`service/src/social.js`) sends them after every change. */
public record State(List<Friend> friends, List<UUID> askedYou, List<UUID> youAsked, List<Invite> invites, Party party) {
    /** Someone and whether they have the game open. */
    public record Friend(UUID player, boolean here) {
    }

    public record Invite(String party, UUID by) {
    }

    /**
     * `voice` is the word that opens the voice call. Only members know it. `server` is where the leader plays, empty for
     * nowhere and null when the service is too old to say. `chat` is whether the service passes messages on.
     */
    public record Party(String id, UUID leader, String voice, String server, boolean chat, List<Friend> members, List<UUID> invited) {
        public boolean has(UUID player) {
            return this.members.stream().anyMatch(member -> member.player.equals(player));
        }
    }

    public boolean isFriend(UUID player) {
        return this.friends.stream().anyMatch(friend -> friend.player.equals(player));
    }
}
