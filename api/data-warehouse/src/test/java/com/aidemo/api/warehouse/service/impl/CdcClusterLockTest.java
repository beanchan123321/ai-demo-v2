//@AI-GEN:2026-10-16 [NEW] by [GLM] CHB
package com.aidemo.api.warehouse.service.impl;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CdcClusterLockTest {

    @Test
    void runsActionAndReleasesLockWhenAcquired() throws Exception {
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        Connection connection = mock(Connection.class);
        PreparedStatement acquireStatement = mock(PreparedStatement.class);
        PreparedStatement releaseStatement = mock(PreparedStatement.class);
        ResultSet acquired = mock(ResultSet.class);
        ResultSet released = mock(ResultSet.class);
        when(connection.prepareStatement("SELECT GET_LOCK(?, 0)")).thenReturn(acquireStatement);
        when(connection.prepareStatement("SELECT RELEASE_LOCK(?)")).thenReturn(releaseStatement);
        when(acquireStatement.executeQuery()).thenReturn(acquired);
        when(releaseStatement.executeQuery()).thenReturn(released);
        when(acquired.next()).thenReturn(true);
        when(acquired.getInt(1)).thenReturn(1);
        when(released.next()).thenReturn(true);
        when(released.getInt(1)).thenReturn(1);
        when(jdbcTemplate.execute(any(ConnectionCallback.class))).thenAnswer(invocation -> {
            ConnectionCallback<?> callback = invocation.getArgument(0);
            return callback.doInConnection(connection);
        });

        CdcClusterLock clusterLock = new CdcClusterLock(jdbcTemplate);
        boolean[] invoked = {false};

        boolean locked = clusterLock.tryRun(CdcClusterLock.CONTROL_LOCK, () -> invoked[0] = true);

        assertTrue(locked);
        assertTrue(invoked[0]);
        verify(acquireStatement).setString(1, CdcClusterLock.CONTROL_LOCK);
        verify(releaseStatement).setString(1, CdcClusterLock.CONTROL_LOCK);
    }

    @Test
    void doesNotRunActionWhenAnotherNodeOwnsLock() throws Exception {
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        Connection connection = mock(Connection.class);
        PreparedStatement acquireStatement = mock(PreparedStatement.class);
        ResultSet acquired = mock(ResultSet.class);
        when(connection.prepareStatement("SELECT GET_LOCK(?, 0)")).thenReturn(acquireStatement);
        when(acquireStatement.executeQuery()).thenReturn(acquired);
        when(acquired.next()).thenReturn(true);
        when(acquired.getInt(1)).thenReturn(0);
        when(jdbcTemplate.execute(any(ConnectionCallback.class))).thenAnswer(invocation -> {
            ConnectionCallback<?> callback = invocation.getArgument(0);
            return callback.doInConnection(connection);
        });

        CdcClusterLock clusterLock = new CdcClusterLock(jdbcTemplate);
        boolean[] invoked = {false};

        boolean locked = clusterLock.tryRun(CdcClusterLock.CONTROL_LOCK, () -> invoked[0] = true);

        assertFalse(locked);
        assertFalse(invoked[0]);
        verify(connection, never()).prepareStatement("SELECT RELEASE_LOCK(?)");
    }
}
