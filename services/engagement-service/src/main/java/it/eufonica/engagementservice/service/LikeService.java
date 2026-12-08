package it.eufonica.engagementservice.service;

import it.eufonica.exception.client.NotFoundException;

import java.util.Set;
import java.util.UUID;

public interface LikeService {
    /**
     * Likes a playlist on behalf of the user corresponding to the current caller.
     *
     * <p>If the playlist is already liked by the user, the operation is a no-op.
     *
     * <p>Creates a {@code PlaylistLike} between the playlist and the user.
     *
     * @param playlistId the id of the playlist to like
     *
     * @throws NotFoundException if either the playlist does not exist, or the caller is not
     * the playlist owner and the playlist is {@code PRIVATE}
     */
    void likePlaylist(UUID playlistId);

    /**
     * Removes the caller's like from the given playlist, if present.
     *
     * <p>If the caller has not liked the playlist, this is a no-op.
     *
     * @param playlistId the id of the playlist to unlike
     *
     * @throws NotFoundException if either the playlist does not exist, or the caller is not
     * the playlist owner and the playlist is {@code PRIVATE}
     */
    void unlikePlaylist(UUID playlistId);

    /**
     * Checks which of the specified playlists are liked by the current caller.
     *
     * @param playlistIds the ids of the playlists to check
     *
     * @return A set containing the ids of the playlists liked by the current caller
     * @throws NotFoundException if one of the playlists doesn't exist, or is {@code PRIVATE}
     * and the caller is not its owner
     */
    Set<UUID> checkPlaylistLikes(Set<UUID> playlistIds);

    /**
     * Likes a song on behalf of the song corresponding to the current caller
     *
     * <p>If the song is already liked by the user, the operation is a no-op.
     *
     * <p>Creates a {@code SongLike} between the song and the user.
     *
     * @param songId the id of the song to like
     * @throws NotFoundException if the song doesn't exist
     */
    void likeSong(UUID songId);

    /**
     * Removes the caller's like from  the given song, if present.
     *
     * <p>If the caller has not liked the song, this is a no-op.
     *
     * @param songId the id of the song to unlike
     * @throws NotFoundException if the song doesn't exist
     */
    void unlikeSong(UUID songId);

    /**
     * Checks which of the specified songs are liked by the current caller.
     *
     * @param songIds the ids of the songs to check
     *
     * @return A set containing the ids of the songs liked by the current caller
     * @throws NotFoundException ìf one of the songs doesn't exist
     */
    Set<UUID> checkLikedSongs(Set<UUID> songIds);
}
