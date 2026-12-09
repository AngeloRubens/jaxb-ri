package ws;

import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlAttribute;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlRootElement;
import jakarta.xml.bind.annotation.XmlValue;

import java.util.ArrayList;
import java.util.List;

/**
 * Benchmark models, the same shapes as perf-bench's Models without the Jackson annotations.
 * Catalog/Book: attribute + text. FieldCatalog/Row: four typed child elements per row.
 * The two roots have distinct element names so that one JAXBContext can hold both.
 */
public final class Models {
    private Models() {}

    @XmlRootElement(name = "catalog")
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class Catalog {
        @XmlElement(name = "book")
        public List<Book> books = new ArrayList<>();
    }

    @XmlAccessorType(XmlAccessType.FIELD)
    public static class Book {
        @XmlAttribute
        public int id;
        @XmlValue
        public String title;
    }

    @XmlRootElement(name = "fieldCatalog")
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class FieldCatalog {
        @XmlElement(name = "row")
        public List<Row> rows = new ArrayList<>();
    }

    @XmlAccessorType(XmlAccessType.FIELD)
    public static class Row {
        @XmlElement public int id;
        @XmlElement public String name;
        @XmlElement public double score;
        @XmlElement public boolean active;
    }

    public static Catalog catalog(int count) {
        Catalog catalog = new Catalog();
        for (int i = 0; i < count; i++) {
            Book book = new Book();
            book.id = i;
            book.title = "XML book " + i + " - SIMDXML";
            catalog.books.add(book);
        }
        return catalog;
    }

    /** Use 32 or 256 for the rows32 / rows256 fixtures. */
    public static FieldCatalog fieldRows(int count) {
        FieldCatalog c = new FieldCatalog();
        for (int i = 0; i < count; i++) {
            Row r = new Row();
            r.id = i; r.name = "row " + i; r.score = i + 0.5; r.active = true;
            c.rows.add(r);
        }
        return c;
    }

    /** Canonical string form of a graph, used to verify the round trip returns the same data. */
    public static String describe(Object o) {
        StringBuilder b = new StringBuilder(o.getClass().getSimpleName()).append('[');
        if (o instanceof Catalog c) for (Book x : c.books) b.append(x.id).append('/').append(x.title).append(';');
        else if (o instanceof FieldCatalog c) for (Row x : c.rows) b.append(x.id).append('/').append(x.name).append('/').append(x.score).append('/').append(x.active).append(';');
        else throw new IllegalArgumentException(String.valueOf(o));
        return b.append(']').toString();
    }
}
