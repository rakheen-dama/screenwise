package za.co.screenwise.app.platform;

import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.RecoverableDataAccessException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.transaction.CannotCreateTransactionException;

/** Tells a database that is away from a query that is wrong (ADR 0011). */
public final class DatabaseFailures {

    private DatabaseFailures() {}

    /**
     * True for the failures that mean the database is not reachable or not answering, which waiting
     * can outlast. Spring files a failed connection under {@link DataAccessResourceFailureException},
     * a non-transient type, so the list is explicit rather than {@link TransientDataAccessException}
     * alone. Starting a transaction without a connection is a {@link CannotCreateTransactionException};
     * other transaction failures (an unexpected rollback, a misuse) are bugs, not an outage.
     */
    public static boolean unreachable(Throwable e) {
        return e instanceof DataAccessResourceFailureException
                || e instanceof TransientDataAccessException
                || e instanceof RecoverableDataAccessException
                || e instanceof CannotCreateTransactionException;
    }
}
