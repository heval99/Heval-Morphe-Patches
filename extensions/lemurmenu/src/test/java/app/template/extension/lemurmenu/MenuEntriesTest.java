package app.template.extension.lemurmenu;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class MenuEntriesTest {
    private static final List<String> ROWS = Arrays.asList("action_extensions", "action_window", "action_copy_link", "type_6", "type_7");

    @Test
    public void namesAreSplitAndTrimmed() {
        assertEquals(Arrays.asList("action_window", "type_8"), MenuEntries.parse("action_window, type_8,,"));
        assertEquals(Collections.emptyList(), MenuEntries.parse(""));
    }

    @Test
    public void chosenRowsComeFirstInTheChosenOrder() {
        assertEquals(Arrays.asList("type_6", "action_copy_link", "action_extensions", "action_window", "type_7"),
                MenuEntries.order(ROWS, Arrays.asList("type_6", "action_copy_link")));
    }

    @Test
    public void aRowThisPageDoesNotHaveIsSkipped() {
        assertEquals(Arrays.asList("type_7", "action_extensions", "action_window", "action_copy_link", "type_6"),
                MenuEntries.order(ROWS, Arrays.asList("action_password", "type_7", "type_7")));
    }

    @Test
    public void rowsWithoutANameStayInTheirOrder() {
        assertEquals(Arrays.asList("b", null, "a", null), MenuEntries.order(Arrays.asList(null, "a", null, "b"), Collections.singletonList("b")));
        assertEquals(ROWS, MenuEntries.order(ROWS, Collections.emptyList()));
    }
}
