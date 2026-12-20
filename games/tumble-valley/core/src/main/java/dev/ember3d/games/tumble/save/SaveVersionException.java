package dev.ember3d.games.tumble.save;

/**
 * A save made by another version of the valley's generator (F3-093): its areas would come out different, so it is
 * refused until a migration is written. The message is for the player.
 */
public final class SaveVersionException extends Exception {

    private static final long serialVersionUID = 1L;

    public SaveVersionException(String message) {
        super(message);
    }
}
