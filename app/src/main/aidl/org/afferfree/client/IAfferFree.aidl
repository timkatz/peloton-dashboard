package org.afferfree.client;
import android.os.Bundle;

// Read-only prefix of AfferFree's stable API. Only transaction 1 belongs here.
interface IAfferFree {
    @nullable Bundle getLatest();
}
