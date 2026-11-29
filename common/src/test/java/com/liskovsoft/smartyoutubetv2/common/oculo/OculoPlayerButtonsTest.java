package com.liskovsoft.smartyoutubetv2.common.oculo;

import org.junit.Test;

import java.util.HashSet;
import java.util.Set;

import static com.liskovsoft.smartyoutubetv2.common.prefs.PlayerTweaksData.*;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

public class OculoPlayerButtonsTest {
    @Test
    public void defaultIsTheApprovedBar() {
        int d = OculoPlayerButtons.DEFAULT;
        assertEquals(12, OculoPlayerButtons.count(d));
        assertEquals(OculoPlayerButtons.MAX_ON_BAR, OculoPlayerButtons.count(d));
        for (int button : new int[] {PLAYER_BUTTON_OPEN_CHANNEL, PLAYER_BUTTON_VIDEO_INFO, PLAYER_BUTTON_SUBSCRIBE,
                PLAYER_BUTTON_PREVIOUS, PLAYER_BUTTON_PLAY_PAUSE, PLAYER_BUTTON_NEXT, PLAYER_BUTTON_LIKE,
                PLAYER_BUTTON_DISLIKE, PLAYER_BUTTON_CHAT, PLAYER_BUTTON_ADD_TO_PLAYLIST, PLAYER_BUTTON_SUBTITLES,
                PLAYER_BUTTON_HIGH_QUALITY}) {
            assertTrue(Integer.toBinaryString(button), (d & button) != 0);
        }
        // Moved to the gear panel
        for (int button : new int[] {PLAYER_BUTTON_VIDEO_SPEED, PLAYER_BUTTON_REPEAT_MODE, PLAYER_BUTTON_PIP,
                PLAYER_BUTTON_SCREEN_DIMMING, PLAYER_BUTTON_SEARCH, PLAYER_BUTTON_VIDEO_STATS}) {
            assertEquals(0, d & button);
        }
    }

    @Test
    public void upstreamDefaultReadsAsOculoDefault() {
        assertEquals(OculoPlayerButtons.DEFAULT, OculoPlayerButtons.effective(PLAYER_BUTTON_DEFAULT));
        assertTrue(OculoPlayerButtons.needsRewrite(PLAYER_BUTTON_DEFAULT));
        assertFalse(OculoPlayerButtons.needsRewrite(OculoPlayerButtons.DEFAULT));
    }

    @Test
    public void gearAlwaysOnStatsNever() {
        int noGear = OculoPlayerButtons.DEFAULT & ~PLAYER_BUTTON_HIGH_QUALITY;
        assertTrue((OculoPlayerButtons.effective(noGear) & PLAYER_BUTTON_HIGH_QUALITY) != 0);
        int withStats = OculoPlayerButtons.DEFAULT & ~PLAYER_BUTTON_LIKE | PLAYER_BUTTON_VIDEO_STATS;
        assertEquals(0, OculoPlayerButtons.effective(withStats) & PLAYER_BUTTON_VIDEO_STATS);
        assertFalse(OculoPlayerButtons.isConfigurable(PLAYER_BUTTON_HIGH_QUALITY));
        assertFalse(OculoPlayerButtons.isConfigurable(PLAYER_BUTTON_VIDEO_STATS));
        assertEquals(OculoPlayerButtons.DEFAULT, OculoPlayerButtons.toggle(OculoPlayerButtons.DEFAULT, PLAYER_BUTTON_HIGH_QUALITY, false));
        // Only the gear: still a bar
        assertEquals(PLAYER_BUTTON_HIGH_QUALITY, OculoPlayerButtons.effective(0));
    }

    @Test
    public void capOfTwelve() {
        int full = OculoPlayerButtons.DEFAULT;
        assertFalse(OculoPlayerButtons.canTurnOn(full, PLAYER_BUTTON_VIDEO_SPEED));
        assertEquals(full, OculoPlayerButtons.toggle(full, PLAYER_BUTTON_VIDEO_SPEED, true));
        assertTrue(OculoPlayerButtons.canTurnOn(full, PLAYER_BUTTON_LIKE)); // already on
        int eleven = OculoPlayerButtons.toggle(full, PLAYER_BUTTON_LIKE, false);
        assertEquals(11, OculoPlayerButtons.count(eleven));
        assertTrue(OculoPlayerButtons.canTurnOn(eleven, PLAYER_BUTTON_VIDEO_SPEED));
        int withSpeed = OculoPlayerButtons.toggle(eleven, PLAYER_BUTTON_VIDEO_SPEED, true);
        assertEquals(12, OculoPlayerButtons.count(withSpeed));
        assertTrue(OculoPlayerButtons.isOnBar(withSpeed, PLAYER_BUTTON_VIDEO_SPEED));

        // Everything on (e.g. an old custom value): 12 kept, in bar order, the gear among them
        int all = 0;
        for (int button : OculoPlayerButtons.ORDER) {
            all |= button;
        }
        int capped = OculoPlayerButtons.effective(all);
        assertEquals(12, OculoPlayerButtons.count(capped));
        assertTrue((capped & PLAYER_BUTTON_HIGH_QUALITY) != 0);
        assertTrue((capped & PLAYER_BUTTON_OPEN_CHANNEL) != 0);
        assertEquals(0, capped & PLAYER_BUTTON_CONTENT_BLOCK);
        assertTrue(OculoPlayerButtons.needsRewrite(all));
    }

    @Test
    public void groupsFollowTheBoard() {
        assertArrayEquals(new int[] {PLAYER_BUTTON_OPEN_CHANNEL, PLAYER_BUTTON_VIDEO_INFO, PLAYER_BUTTON_SUBSCRIBE},
                OculoPlayerButtons.inGroup(OculoPlayerButtons.GROUP_CHANNEL));
        int[] playback = OculoPlayerButtons.inGroup(OculoPlayerButtons.GROUP_PLAYBACK);
        assertEquals(PLAYER_BUTTON_PREVIOUS, playback[0]);
        assertEquals(PLAYER_BUTTON_PLAY_PAUSE, playback[1]);
        assertEquals(PLAYER_BUTTON_NEXT, playback[2]);
        int[] actions = OculoPlayerButtons.inGroup(OculoPlayerButtons.GROUP_ACTIONS);
        assertArrayEquals(new int[] {PLAYER_BUTTON_LIKE, PLAYER_BUTTON_DISLIKE, PLAYER_BUTTON_CHAT, PLAYER_BUTTON_ADD_TO_PLAYLIST},
                new int[] {actions[0], actions[1], actions[2], actions[3]});
        int[] more = OculoPlayerButtons.inGroup(OculoPlayerButtons.GROUP_MORE);
        assertEquals(PLAYER_BUTTON_SUBTITLES, more[0]);
        assertEquals("the gear is last", PLAYER_BUTTON_HIGH_QUALITY, more[more.length - 1]);

        // Every upstream button but Video stats has exactly one place, groups in bar order
        Set<Integer> seen = new HashSet<>();
        int lastGroup = 0;
        for (int button : OculoPlayerButtons.ORDER) {
            assertTrue("twice: " + button, seen.add(button));
            int group = OculoPlayerButtons.groupOf(button);
            assertTrue("groups in bar order", group >= lastGroup);
            lastGroup = group;
        }
        assertEquals(26, seen.size()); // 27 upstream buttons, Video stats never on the bar
        assertEquals(-1, OculoPlayerButtons.indexOf(PLAYER_BUTTON_VIDEO_STATS));
    }

    @Test
    public void gearPanelListsWhatIsOff() {
        int[] off = OculoPlayerButtons.offBar(OculoPlayerButtons.DEFAULT);
        // The board's order first
        assertArrayEquals(OculoPlayerButtons.PANEL_FIRST, new int[] {off[0], off[1], off[2], off[3], off[4]});
        assertEquals(PLAYER_BUTTON_VIDEO_SPEED, off[0]);
        for (int button : off) {
            assertEquals("off-bar buttons only", 0, OculoPlayerButtons.DEFAULT & button);
            assertNotEquals(PLAYER_BUTTON_HIGH_QUALITY, button);
        }
        assertEquals(26 - 12, off.length);

        // A button turned off reaches the panel; one turned on leaves it
        int noChannel = OculoPlayerButtons.toggle(OculoPlayerButtons.DEFAULT, PLAYER_BUTTON_OPEN_CHANNEL, false);
        assertTrue(contains(OculoPlayerButtons.offBar(noChannel), PLAYER_BUTTON_OPEN_CHANNEL));
        int withSpeed = OculoPlayerButtons.toggle(noChannel, PLAYER_BUTTON_VIDEO_SPEED, true);
        assertFalse(contains(OculoPlayerButtons.offBar(withSpeed), PLAYER_BUTTON_VIDEO_SPEED));
    }

    @Test
    public void panelRowsBehaveLikeTheirButtons() {
        assertTrue(OculoPlayerPanel.usesLongPress(PLAYER_BUTTON_REPEAT_MODE)); // the list of modes
        assertTrue(OculoPlayerPanel.opensList(PLAYER_BUTTON_VIDEO_SPEED));
        assertFalse(OculoPlayerPanel.opensList(PLAYER_BUTTON_VIDEO_STATS)); // acts on the video: panel closes
        assertFalse(OculoPlayerPanel.opensList(PLAYER_BUTTON_SEARCH));
    }

    private static boolean contains(int[] values, int value) {
        for (int v : values) {
            if (v == value) {
                return true;
            }
        }
        return false;
    }
}
