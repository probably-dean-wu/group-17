package org.accessgraph.view;

import java.awt.BasicStroke;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;

/**
 * The small symbols on buttons that have no room for words. Each is drawn in a box 18 pixels square and is
 * filled in the button's text colour, so the symbols follow the light and dark appearances with everything
 * else.
 */
final class Glyphs {
    private static final BasicStroke PEN = new BasicStroke(1.7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);

    private Glyphs() { }

    /** A window with a side panel marked off: shows or hides the journey panel. */
    static Shape sidebar() {
        Area shape = drawn(new RoundRectangle2D.Double(1.6, 3.2, 14.8, 11.6, 4.4, 4.4), new Line2D.Double(7, 3.6, 7,
                14.4));
        shape.add(new Area(new BasicStroke(1.3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND).createStrokedShape(
                new Line2D.Double(3.9, 6.6, 4.9, 6.6))));
        shape.add(new Area(new BasicStroke(1.3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND).createStrokedShape(
                new Line2D.Double(3.9, 9, 4.9, 9))));
        return shape;
    }

    /** A magnifying glass: search. */
    static Shape magnifier() {
        return drawn(new Ellipse2D.Double(2.6, 2.6, 10, 10), new Line2D.Double(11.4, 11.4, 15.6, 15.6));
    }

    /** An arrow that sets off and turns: a journey. */
    static Shape route() {
        Path2D.Double way = new Path2D.Double();
        way.moveTo(4.2, 15.8);
        way.lineTo(4.2, 10);
        way.quadTo(4.2, 6, 8.2, 6);
        way.lineTo(14.6, 6);
        Path2D.Double head = new Path2D.Double();
        head.moveTo(11.4, 2.6);
        head.lineTo(14.9, 6);
        head.lineTo(11.4, 9.4);
        return drawn(way, head);
    }

    /** A warning triangle: disruptions. */
    static Shape warning() {
        Path2D.Double triangle = new Path2D.Double();
        triangle.moveTo(9, 2.6);
        triangle.lineTo(16.2, 14.9);
        triangle.lineTo(1.8, 14.9);
        triangle.closePath();
        Area shape = drawn(triangle, new Line2D.Double(9, 7.2, 9, 10.6));
        shape.add(new Area(new Ellipse2D.Double(8.05, 11.9, 1.9, 1.9)));
        return shape;
    }

    /** A bookmark: saved trips. */
    static Shape bookmark() {
        Path2D.Double mark = new Path2D.Double();
        mark.moveTo(5, 2.6);
        mark.lineTo(13, 2.6);
        mark.lineTo(13, 15.6);
        mark.lineTo(9, 12.4);
        mark.lineTo(5, 15.6);
        mark.closePath();
        return drawn(mark);
    }

    /** A head and shoulders: the passenger's profile. */
    static Shape person() {
        return drawn(new Ellipse2D.Double(6.1, 2.4, 5.8, 5.8), new Arc2D.Double(3, 10.6, 12, 11, 0, 180, Arc2D.OPEN));
    }

    /** A folded map: how the map is shown. */
    static Shape map() {
        Path2D.Double sheet = new Path2D.Double();
        sheet.moveTo(2, 4.6);
        sheet.lineTo(6.6, 2.9);
        sheet.lineTo(11.4, 4.8);
        sheet.lineTo(16, 3.1);
        sheet.lineTo(16, 13.5);
        sheet.lineTo(11.4, 15.2);
        sheet.lineTo(6.6, 13.3);
        sheet.lineTo(2, 15);
        sheet.closePath();
        return drawn(sheet, new Line2D.Double(6.6, 3.2, 6.6, 13), new Line2D.Double(11.4, 5.1, 11.4, 14.9));
    }

    /** An arrowhead pointing up and to the right, the usual sign for "my location". */
    static Shape arrow() {
        return AffineTransform.getScaleInstance(18 / 14.0,
                18 / 14.0).createTransformedShape(GlassButton.locationArrow());
    }

    /** A plain dot, for a section that has no symbol of its own. */
    static Shape dot() {
        return new Ellipse2D.Double(6, 6, 6, 6);
    }

    /** The symbol for one of the journey panel's sections, chosen by its title. */
    static Shape forSection(String title) {
        switch (title) {
            case "Plan route": return route();
            case "Disruptions": return warning();
            case "Saved trips": return bookmark();
            case "Profile": return person();
            default: return dot();
        }
    }

    /** The outlines of some shapes as one filled shape, as if drawn with a round pen. */
    private static Area drawn(Shape... outlines) {
        Area shape = new Area();
        for (Shape outline : outlines) {
            shape.add(new Area(PEN.createStrokedShape(outline)));
        }
        return shape;
    }
}
