import com.louis.app.cavity.domain.grape.QuantifiedGrapeHelper
import com.louis.app.cavity.ui.addbottle.viewmodel.QGrapeUiModel
import org.junit.Assert.assertEquals
import org.junit.Test

class QuantifiedGrapeHelperTest {
    @Test
    fun restoredPercentagesAreIncludedInTotal() {
        val helper = QuantifiedGrapeHelper()
        helper.restore(listOf(QGrapeUiModel(1L, "Merlot", 70)))

        assertEquals(0, helper.requestAddQGrape())
        assertEquals(100, helper.requestUpdateQGrape(oldValue = 70, newValue = 100))
    }
}
