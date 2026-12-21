package io.ltr8.test.bind;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataBindException;
import io.ltr8.bind.DataClass;
import io.ltr8.bind.DataNameBinder;
import io.ltr8.bind.annotation.Typename;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@link DataNameBinder#ofClasses}: a class binds under the name it declares for itself, and under no other. */
public class ClassNameBinderTest {

    @Typename(name = "shop.order")
    public record Order(String id) {
    }

    @Typename(name = "shop.line")
    public record Line(int quantity) {
    }

    @Typename(name = "shop.order")
    public record OtherOrder(String ref) {
    }

    @Typename(name = " ")
    public record Blank(String id) {
    }

    public record Unnamed(String id) {
    }

    /** A schema held as one class: its types are its member classes, and the class lists them. */
    public static final class Catalogue {

        @Typename(name = "catalogue.item")
        public record Item(String sku, Price price) {
        }

        @Typename(name = "catalogue.price")
        public record Price(long cents) {
        }

        private Catalogue() {
        }
    }

    @Test
    void aSchemaHeldAsOneClassBindsItsMemberClasses() throws DataBindException {
        DataBindContext context = DataBindContext.builder()
                .nameBinder(DataNameBinder.ofClasses(List.of(Catalogue.class.getClasses()))).build();

        assertEquals(Catalogue.Item.class, context.getDescriptor("catalogue.item").typeClass());
        assertEquals(Catalogue.Price.class, context.getDescriptor("catalogue.price").typeClass());
    }

    @Test
    void eachClassBindsUnderTheNameItDeclares() throws DataBindException {
        DataNameBinder binder = DataNameBinder.ofClasses(List.of(Order.class, Line.class));

        assertEquals(Order.class, binder.resolve("shop.order"));
        assertEquals(Line.class, binder.resolve("shop.line"));
        assertEquals(Line.class, binder.resolve("any namespace", "shop.line"));
    }

    @Test
    void theNameAContextResolvesIsTheOneTheDescriptorReports() throws DataBindException {
        DataBindContext context = DataBindContext.builder()
                .nameBinder(DataNameBinder.ofClasses(List.of(Order.class))).build();

        DataClass described = context.getDescriptor("shop.order");

        assertEquals(Order.class, described.typeClass());
        assertEquals(Optional.of("shop.order"), described.typeName());
    }

    @Test
    void aNameNoClassDeclaresIsRefusedNamingTheNamesDeclared() {
        DataNameBinder binder = DataNameBinder.ofClasses(List.of(Order.class, Line.class));

        DataBindException refused = assertThrows(DataBindException.class, () -> binder.resolve("Order"));

        assertTrue(refused.getMessage().contains("'Order' is not bound"), refused.getMessage());
        assertTrue(refused.getMessage().contains("shop.order"), refused.getMessage());
        assertTrue(refused.getMessage().contains("shop.line"), refused.getMessage());
    }

    @Test
    void aClassDeclaringNoNameIsRefusedNamingIt() {
        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> DataNameBinder.ofClasses(List.of(Order.class, Unnamed.class)));

        assertTrue(refused.getMessage().contains(Unnamed.class.getName() + " carries no @Typename"),
                refused.getMessage());
    }

    @Test
    void aClassDeclaringABlankNameIsRefusedNamingIt() {
        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> DataNameBinder.ofClasses(List.of(Blank.class)));

        assertTrue(refused.getMessage().contains(Blank.class.getName() + " carries a blank @Typename"),
                refused.getMessage());
    }

    @Test
    void twoClassesDeclaringOneNameAreRefusedNamingBoth() {
        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> DataNameBinder.ofClasses(List.of(Order.class, Line.class, OtherOrder.class)));

        assertTrue(refused.getMessage().contains(Order.class.getName()), refused.getMessage());
        assertTrue(refused.getMessage().contains(OtherOrder.class.getName()), refused.getMessage());
        assertTrue(refused.getMessage().contains("'shop.order'"), refused.getMessage());
    }

    @Test
    void oneClassGivenTwiceIsOneClass() throws DataBindException {
        DataNameBinder binder = DataNameBinder.ofClasses(List.of(Order.class, Order.class));

        assertEquals(Order.class, binder.resolve("shop.order"));
    }
}
