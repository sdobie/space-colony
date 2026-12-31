package spacecolony.tutorial;

import java.util.List;
import spacecolony.engine.Selection;
import spacecolony.engine.Speed;
import spacecolony.sim.BuildingType;
import spacecolony.sim.Road;
import spacecolony.sim.Site;
import spacecolony.sim.World;

/**
 * The tutorial's steps (Plan 6 §5.3, rewritten for Plan 16's opening): start the clock, place the
 * first buildings, finish chapter 1, then dig and research. Completion tests look only at game state,
 * so a player learns by using the real controls.
 */
public final class TutorialScript {
    // Component names the panels set (their TARGET_* constants); `tutorial` can't import `ui`,
    // so TutorialTargetsTest checks that these copies match.
    public static final String T_X1 = "topbar.speed.x1";
    public static final String T_X16 = "topbar.speed.x16";
    public static final String T_TECH = "topbar.tech";
    public static final String T_GOALS = "topbar.goals";
    public static final String T_COLONY_LIST = "colonylist";
    public static final String T_DETAIL = "detail";
    /** The card with the current chapter's steps (RoadCard.TARGET). */
    public static final String T_ROAD = "road";
    /** The build bar's buttons are this and the building's type (BuildBar.BUTTON_PREFIX). */
    public static final String T_BUILD = "build.";

    public static final String HUB = "site-earth-hub";
    /** The Earth Hub card in the colony list (ColonyListPanel.cardName(HUB)). */
    public static final String T_HUB_CARD = T_COLONY_LIST + ".card:" + HUB;

    private TutorialScript() {}

    public static List<TutorialStep> steps() {
        return List.of(
            manual("welcome", "Welcome to Space Colony",
                "<p>You lead forty people camped around a depot by a river on Earth. This is <b>Earth Hub</b>. Make it"
                + " a town that feeds itself, learn to build rockets, and launch the first one.</p>"
                + "<p>After that the solar system is yours to settle. This tutorial covers the first few weeks."
                + " The game is paused for now.</p>",
                List.of()),
            manual("road", "The road to space",
                "<p>This card lists what to do next. Finish a chapter and Earth sends building materials.</p>"
                + "<p>The steps can be done in any order, and more than one at a time.</p>",
                List.of(T_ROAD)),
            auto("start-clock", "Start the clock",
                "<p>Press <b>1×</b> in the top bar to start time. One tick is one day, and what you order"
                + " starts on the next one. The faster speeds and pause sit next to it.</p>",
                List.of(T_X1), null,
                c -> c.speed() != Speed.PAUSED || reached(c.world(), Road.Chapter.STANDING)),
            build("build-pump", "Water first", BuildingType.WATER_PUMP,
                "<p>Click <b>Pump</b> in the bar along the bottom, then click the river bank where the outline"
                + " turns green. A pump stands with its feet in the water.</p>"
                + "<p>Drag to move the view, right-drag to turn it and use the wheel to zoom.</p>"),
            build("build-farm", "Then food", BuildingType.FARM,
                "<p>Place a <b>Farm</b> on open ground. Farms like good soil near the river: the line above the"
                + " bar says how good a spot is. <b>R</b> turns the building.</p>"
                + "<p>Buildings cost METAL and COMPONENTS and take a few days to go up. Watch the crane.</p>"),
            build("build-power", "Turn the lights on", BuildingType.POWER_PLANT,
                "<p>Pumps, farms and most other buildings need power. Place a <b>Power</b> plant and they start"
                + " working.</p>"),
            auto("select-hub", "Look at your colony",
                "<p>Click <b>Earth Hub</b> in the colony list on the left.</p>",
                List.of(T_HUB_CARD, T_COLONY_LIST), null,
                c -> Selection.site(HUB).equals(c.selection())),
            manual("read-dock", "Reading a colony",
                "<p>This panel shows people, morale, and how many jobs are filled. A building short of workers"
                + " makes less.</p>"
                + "<p>Below are the stocks, their change per day and how long they will last. Click one to see what"
                + " makes and uses it. Watch food and water.</p>"
                + "<p>Click a building in the colony to upgrade it, repair it or change who gets workers first.</p>",
                List.of(T_DETAIL)),
            build("build-habitat", "Room to grow", BuildingType.HABITAT,
                "<p>People arrive while there are homes, food and water. Place a <b>Habitat</b> to house more of"
                + " them. More people fill more jobs.</p>"),
            auto("foothold", "Finish the chapter",
                "<p>You need 60 people, with food and water holding steady. Try <b>16×</b> while you wait. The"
                + " card on the left shows what is left.</p>",
                List.of(T_X16), null,
                c -> reached(c.world(), Road.Chapter.STANDING)),
            build("build-mine", "Dig", BuildingType.MINE,
                "<p>Chapter 2 is about making your own materials. Place a <b>Mine</b>, and look for rocky ground:"
                + " a mine digs more there.</p>"
                + "<p>A furnace or refinery then turns its ORE into METAL.</p>"),
            build("build-lab", "Build a research lab", BuildingType.RESEARCH_LAB,
                "<p>Buildings with a padlock need research, and research needs a lab. Place a <b>Lab</b>.</p>"),
            auto("research", "Start researching",
                "<p>Open <b>Tech</b> in the top bar and click <b>Metalworking</b>, which opens the refinery."
                + " Manufacturing, Fuel Chemistry, Rocketry and Orbital Launch lead on from there to your"
                + " spaceport.</p>",
                List.of(T_TECH), null,
                c -> c.world().tech.activeId != null || !c.world().tech.researched.isEmpty()),
            manual("goals", "Goals",
                "<p><b>Goals</b> in the top bar lists other things to aim for, each with a reward. None of them"
                + " end the game.</p>",
                List.of(T_GOALS)),
            manual("finish", "You're ready",
                "<p>Follow the card on the left: smelt metal, build a factory, grow to 200 people, then raise your"
                + " spaceport a stage at a time and press Launch.</p>"
                + "<p>Press <b>Keep playing</b> to carry on with this game (random events switch on and"
                + " you can save), or <b>Main menu</b> to leave.</p>",
                List.of()));
    }

    /** A step that asks for one building, done once it is ordered and on the ground. */
    private static TutorialStep build(String id, String title, BuildingType type, String html) {
        return auto(id, title, html, List.of(T_BUILD + type), "Open the Colony tab above first.",
            c -> hasBuilding(c.world(), type));
    }

    private static boolean reached(World w, Road.Chapter chapter) { return w.chapter.compareTo(chapter) >= 0; }

    private static TutorialStep manual(String id, String title, String html, List<String> targets) {
        return new TutorialStep(id, title, html, targets, null, null);
    }

    private static TutorialStep auto(String id, String title, String html, List<String> targets, String hint,
                                     java.util.function.Predicate<TutorialContext> done) {
        return new TutorialStep(id, title, html, targets, hint, done);
    }

    private static boolean hasBuilding(World w, BuildingType type) {
        Site hub = w.findSite(HUB);
        return hub != null && hub.buildings.stream().anyMatch(b -> b.type == type);
    }
}
