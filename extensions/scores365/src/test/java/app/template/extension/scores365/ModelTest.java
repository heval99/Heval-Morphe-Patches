package app.template.extension.scores365;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import org.junit.Test;

/** The names the patches write into Model.load(). */
public class ModelTest {
    public static class Renamed {
        public int X() {
            return 7;
        }

        public String getOther() {
            return "kept";
        }
    }

    @Test
    public void aNamedGetterIsCalledByItsNameInThisVersion() throws Exception {
        Model.add("ModelTest.getNumber=X;ModelTest.getGone=nothing");
        assertEquals(7, Model.get(new Renamed(), "ModelTest.getNumber"));
        assertThrows(NoSuchMethodException.class, () -> Model.get(new Renamed(), "ModelTest.getGone"));
    }

    @Test
    public void aGetterNoPatchNamedKeepsItsOldName() throws Exception {
        assertEquals("kept", Model.get(new Renamed(), "ModelTest.getOther"));
        assertThrows(NoSuchMethodException.class, () -> Model.get(new Renamed(), "ModelTest.getMissing"));
    }
}
