package wildlife;

import java.util.ArrayList;
import java.util.List;

/** A herd, flock or shoal of one species that moves around a shared centre. */
final class Group {
    final Species sp;
    final List<Animal> members = new ArrayList<>();
    float cx, cy, cz, moveT, landT, fleeT, age, leaveT = -1f;
    boolean landing, landed;
    /** spawned by /wildlife spawn outside the species' time of day: leaves after a while */
    boolean preview;

    Group(Species sp) { this.sp = sp; }

    int alive() { int n = 0; for (Animal a : members) if (!a.dead) n++; return n; }
}
