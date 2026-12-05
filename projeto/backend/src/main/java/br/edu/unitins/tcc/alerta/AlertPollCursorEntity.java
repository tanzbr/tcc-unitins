package br.edu.unitins.tcc.alerta;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "alert_poll_cursor")
public class AlertPollCursorEntity {

    @Id
    private Short id;

    @Column(name = "cursor_at", nullable = false)
    private Instant cursorAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected AlertPollCursorEntity() {
    }

    public Instant getCursorAt() {
        return cursorAt;
    }

    public void advanceTo(Instant cursorAt, Instant updatedAt) {
        if (cursorAt.isAfter(this.cursorAt)) {
            this.cursorAt = cursorAt;
            this.updatedAt = updatedAt;
        }
    }
}
