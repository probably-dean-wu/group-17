package org.accessgraph.view;

import java.awt.AlphaComposite;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.util.function.DoubleConsumer;
import javax.swing.JComponent;
import javax.swing.Timer;

/**
 * Short animations that can be interrupted at any time. With no display, or when the system property
 * {@code accessgraph.reduceMotion} is true, every animation jumps straight to its final state.
 */
final class Anim {
    interface Ease {
        double at(double progress);
    }

    static final Ease LINEAR = progress -> progress;
    /** Starts fast and settles gently. */
    static final Ease SETTLE = progress -> 1 - Math.pow(1 - progress, 3);
    /** Eases in and out, for movement that should not draw attention to itself. */
    static final Ease SMOOTH = progress -> progress < 0.5
            ? 4 * progress * progress * progress : 1 - Math.pow(-2 * progress + 2, 3) / 2;
    /** Overshoots its target a little before settling, like a damped spring. */
    static final Ease SPRING = progress -> 1 + 2.4 * Math.pow(progress - 1, 3) + 1.4 * Math.pow(progress - 1, 2);

    private static final int FRAME_MILLIS = 12;
    private final Timer timer;

    private Anim(Timer timer) {
        this.timer = timer;
    }

    static boolean enabled() {
        return !GraphicsEnvironment.isHeadless() && !Boolean.getBoolean("accessgraph.reduceMotion");
    }

    /** After {@code delay} milliseconds, calls {@code frame} with eased progress running from 0 to 1. */
    static Anim run(int delay, int millis, Ease ease, DoubleConsumer frame) {
        if (!enabled()) {
            frame.accept(1);
            return new Anim(null);
        }
        frame.accept(0);
        long[] start = {0};
        Timer timer = new Timer(FRAME_MILLIS, null);
        timer.setInitialDelay(delay);
        timer.addActionListener(event -> {
            long now = System.nanoTime();
            if (start[0] == 0) {
                start[0] = now;
            }
            double progress = Math.min(1, (now - start[0]) / 1e6 / millis);
            if (progress >= 1) {
                timer.stop();
            }
            frame.accept(ease.at(progress));
        });
        timer.start();
        return new Anim(timer);
    }

    /** A repeating tick for continuous motion. It never starts when motion is reduced. */
    static Timer loop(int millis, Runnable tick) {
        Timer timer = new Timer(millis, event -> tick.run()) {
            @Override public void start() {
                if (enabled()) {
                    super.start();
                }
            }
        };
        timer.setCoalesce(true);
        return timer;
    }

    void stop() {
        if (timer != null) {
            timer.stop();
        }
    }

    /** A number that glides to each new target and repaints its owner while it moves. */
    static final class Value {
        private final JComponent owner;
        private final int millis;
        private final Ease ease;
        private double value;
        private double target;
        private Anim running;

        Value(JComponent owner, double initial, int millis, Ease ease) {
            this.owner = owner;
            this.millis = millis;
            this.ease = ease;
            value = initial;
            target = initial;
        }

        double get() {
            return value;
        }

        double target() {
            return target;
        }

        void jump(double next) {
            if (running != null) {
                running.stop();
            }
            value = next;
            target = next;
            owner.repaint();
        }

        void to(double next) {
            if (next == target) {
                return;
            }
            if (running != null) {
                running.stop();
            }
            double from = value;
            target = next;
            running = run(0, millis, ease, progress -> {
                value = from + (next - from) * progress;
                owner.repaint();
            });
        }
    }

    /** Lets a component arrive: it fades in while it slides and grows into place. */
    static final class Entrance {
        private final JComponent owner;
        private final double fromScale;
        private final double originX;
        private final double originY;
        private double progress = 1;
        private double dx;
        private double dy;
        private double nudge;
        private Anim running;

        /** {@code originX} and {@code originY} are fractions of the component's size that stay fixed as it grows. */
        Entrance(JComponent owner, double fromScale, double originX, double originY) {
            this.owner = owner;
            this.fromScale = fromScale;
            this.originX = originX;
            this.originY = originY;
        }

        Entrance(JComponent owner) {
            this(owner, 0.94, 0.5, 0.5);
        }

        /** Starts {@code dx}, {@code dy} pixels away from the resting position. */
        void play(int delay, int millis, double dx, double dy) {
            if (running != null) {
                running.stop();
            }
            this.dx = dx;
            this.dy = dy;
            running = run(delay, millis, LINEAR, value -> {
                progress = value;
                owner.repaint();
            });
        }

        /** A brief side-to-side shake, the way a sign-in window refuses a wrong password. */
        void shake() {
            run(0, 420, LINEAR, value -> {
                nudge = Math.sin(value * Math.PI * 5) * 9 * (1 - value);
                owner.repaint();
            });
        }

        /** Stops any entrance under way and shows the component where it rests. */
        void settle() {
            if (running != null) {
                running.stop();
            }
            progress = 1;
            owner.repaint();
        }

        boolean resting() {
            return progress >= 1 && nudge == 0;
        }

        /** Graphics moved to where the component appears right now, or null while it is still invisible. */
        Graphics2D begin(Graphics graphics) {
            double opacity = Math.min(1, progress * 2.2);
            if (opacity <= 0) {
                return null;
            }
            double moved = SPRING.at(progress);
            double scale = fromScale + (1 - fromScale) * moved;
            double pivotX = owner.getWidth() * originX;
            double pivotY = owner.getHeight() * originY;
            Graphics2D g = (Graphics2D) graphics.create();
            if (opacity < 1) {
                g.setComposite(AlphaComposite.SrcOver.derive((float) opacity));
            }
            g.translate(pivotX + (1 - moved) * dx + nudge, pivotY + (1 - moved) * dy);
            g.scale(scale, scale);
            g.translate(-pivotX, -pivotY);
            return g;
        }
    }
}
