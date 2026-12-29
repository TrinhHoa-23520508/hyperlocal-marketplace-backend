-- FR-MD-07 (SRS 1.2), UC-AD-06 A5-A7: a dispute upheld for money that went straight from the buyer to the
-- seller (cash, VietQR) creates a seller refund the two parties follow (tab:sm-seller-refund). V24 is left
-- for branch fix/production-blockers (V24__otp_limit_per_ip.sql).

ALTER TABLE disputes DROP CONSTRAINT disputes_resolution_actions_chk;
ALTER TABLE disputes DROP CONSTRAINT disputes_proposed_actions_chk;
ALTER TABLE disputes
    ADD CONSTRAINT disputes_resolution_actions_chk CHECK (resolution_actions <@ ARRAY ['REFUND', 'RELEASE',
        'SELLER_REFUND', 'CANCEL_TRADE', 'RESTORE_SCORE', 'HIDE_REVIEW', 'APPLY_PENALTY']::VARCHAR(15)[]),
    ADD CONSTRAINT disputes_proposed_actions_chk CHECK (proposed_actions <@ ARRAY ['REFUND', 'RELEASE',
        'RESTORE_SCORE', 'HIDE_REVIEW', 'APPLY_PENALTY']::VARCHAR(15)[]);

-- dictionary payments.seller_refunded_at: the seller refunded the buyer directly; never in the ledger
ALTER TABLE payments ADD COLUMN seller_refunded_at TIMESTAMPTZ;

CREATE TABLE seller_refunds
(
    id                  UUID PRIMARY KEY,
    dispute_id          UUID          NOT NULL
        CONSTRAINT seller_refunds_dispute_fk REFERENCES disputes (id)
        CONSTRAINT seller_refunds_dispute_uq UNIQUE,
    transaction_id      UUID          NOT NULL, -- logical -> transactions
    payment_id          UUID,                   -- logical -> payments; NULL for cash
    seller_id           UUID          NOT NULL, -- logical -> users
    buyer_id            UUID          NOT NULL, -- logical -> users
    amount              BIGINT        NOT NULL
        CONSTRAINT seller_refunds_amount_chk CHECK (amount > 0),
    status              VARCHAR(16)   NOT NULL
        CONSTRAINT seller_refunds_status_chk
            CHECK (status IN ('WAITING_ACCOUNT', 'REQUESTED', 'SENT', 'ESCALATED', 'COMPLETED', 'CLOSED')),
    due_at              TIMESTAMPTZ,
    account_deadline_at TIMESTAMPTZ,
    method              VARCHAR(13)
        CONSTRAINT seller_refunds_method_chk CHECK (method IN ('BANK_TRANSFER', 'CASH')),
    proof_keys          VARCHAR(200)[],
    buyer_note          VARCHAR(500),
    escalation_reason   VARCHAR(12)
        CONSTRAINT seller_refunds_escalation_reason_chk CHECK (escalation_reason IN ('OVERDUE', 'NOT_RECEIVED')),
    completion          VARCHAR(15)
        CONSTRAINT seller_refunds_completion_chk
            CHECK (completion IN ('BUYER_CONFIRMED', 'AUTO_CONFIRMED', 'ADMIN_CONFIRMED')),
    close_reason        VARCHAR(13)
        CONSTRAINT seller_refunds_close_reason_chk CHECK (close_reason IN ('NO_ACCOUNT', 'UNCOLLECTABLE')),
    handled_by          UUID,                   -- logical -> users (staff)
    sent_at             TIMESTAMPTZ,
    escalated_at        TIMESTAMPTZ,
    extended_at         TIMESTAMPTZ,
    completed_at        TIMESTAMPTZ,
    closed_at           TIMESTAMPTZ,
    seller_reminded_at  TIMESTAMPTZ,
    buyer_reminded_at   TIMESTAMPTZ,
    created_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    version             BIGINT        NOT NULL DEFAULT 0,
    CONSTRAINT seller_refunds_parties_differ_chk CHECK (seller_id <> buyer_id),
    CONSTRAINT seller_refunds_requested_due_chk CHECK (status <> 'REQUESTED' OR due_at IS NOT NULL),
    CONSTRAINT seller_refunds_waiting_deadline_chk
        CHECK (status <> 'WAITING_ACCOUNT' OR account_deadline_at IS NOT NULL),
    CONSTRAINT seller_refunds_sent_chk CHECK (status <> 'SENT'
        OR (method IS NOT NULL AND sent_at IS NOT NULL AND cardinality(proof_keys) BETWEEN 1 AND 3)),
    CONSTRAINT seller_refunds_escalated_chk CHECK (status <> 'ESCALATED' OR escalation_reason IS NOT NULL),
    CONSTRAINT seller_refunds_completed_chk
        CHECK ((status = 'COMPLETED') = (completion IS NOT NULL AND completed_at IS NOT NULL)),
    CONSTRAINT seller_refunds_closed_chk
        CHECK ((status = 'CLOSED') = (close_reason IS NOT NULL AND closed_at IS NOT NULL))
);
-- the 5-minute job: deadlines, reminders and auto-confirmation of the requests still moving
CREATE INDEX seller_refunds_open_idx ON seller_refunds (status, created_at)
    WHERE status IN ('WAITING_ACCOUNT', 'REQUESTED', 'SENT', 'ESCALATED');
-- PayoutAccountSaved: the buyer's waiting requests; FR-ID-16: the seller's open requests
CREATE INDEX seller_refunds_buyer_idx ON seller_refunds (buyer_id) WHERE status = 'WAITING_ACCOUNT';
CREATE INDEX seller_refunds_seller_idx ON seller_refunds (seller_id)
    WHERE status IN ('WAITING_ACCOUNT', 'REQUESTED', 'SENT', 'ESCALATED');

-- tab:params (SRS 1.2)
INSERT INTO app_parameters (key, value, description)
VALUES ('seller_refund.pay_days', '3', 'Days the seller has to refund the buyer, from when the buyer has a payout account'),
       ('seller_refund.account_wait_days', '7', 'Days to wait for the buyer to add a payout account before closing'),
       ('seller_refund.seller_reminder_hours', '24', 'Hours before the deadline when the seller is reminded'),
       ('seller_refund.buyer_reminder_hours', '24', 'Hours after the seller reported the refund when the buyer is reminded'),
       ('seller_refund.auto_confirm_hours', '72', 'Hours after which a refund the buyer did not answer counts as received')
ON CONFLICT (key) DO NOTHING;
