package com.minecraftcitiesnetwork.pollster.backend;

import org.apache.ibatis.executor.parameter.ParameterHandler;
import org.apache.ibatis.plugin.Interceptor;
import org.apache.ibatis.plugin.Intercepts;
import org.apache.ibatis.plugin.Invocation;
import org.apache.ibatis.plugin.Signature;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.PreparedStatement;
import java.sql.SQLFeatureNotSupportedException;

/**
 * Stops MyBatis asking the driver for parameter types.
 *
 * <p>Since 3.6.0, MyBatis calls {@link PreparedStatement#getParameterMetaData()} to type each parameter
 * that declares no {@code jdbcType}, and has no setting to turn that off. MariaDB Connector/J prepares
 * the statement on the server to answer, an extra round trip, then throws from
 * {@code ParameterMetaData.getParameterType}, which MyBatis swallows. This hands MyBatis a statement
 * that reports no parameter metadata at all, which it remembers, leaving the {@code jdbcType} unset as
 * it was before 3.6.0.
 */
@Intercepts(@Signature(type = ParameterHandler.class, method = "setParameters", args = PreparedStatement.class))
final class SkipParameterMetadata implements Interceptor {

    @Override
    public Object intercept(Invocation invocation) throws Throwable {
        invocation.getArgs()[0] = withoutMetadata((PreparedStatement) invocation.getArgs()[0]);
        return invocation.proceed();
    }

    private static PreparedStatement withoutMetadata(PreparedStatement statement) {
        return (PreparedStatement) Proxy.newProxyInstance(
                SkipParameterMetadata.class.getClassLoader(),
                new Class<?>[]{PreparedStatement.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("getParameterMetaData")) {
                        throw new SQLFeatureNotSupportedException("Parameter metadata costs a round trip");
                    }
                    // Delegating equals would compare the real statement with this proxy.
                    if (method.getName().equals("equals")) {
                        return proxy == args[0];
                    }
                    try {
                        return method.invoke(statement, args);
                    } catch (InvocationTargetException ex) {
                        throw ex.getCause();
                    }
                });
    }
}
