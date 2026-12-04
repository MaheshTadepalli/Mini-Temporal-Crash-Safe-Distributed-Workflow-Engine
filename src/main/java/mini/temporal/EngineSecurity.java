package mini.temporal;

import io.grpc.ClientInterceptors;
import io.grpc.Metadata;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;
import io.grpc.Status;
import io.grpc.stub.MetadataUtils;
import io.grpc.netty.shaded.io.grpc.netty.NettyChannelBuilder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Set;
import mini.temporal.grpc.EngineGrpc;

/** Shared bearer-token and TLS configuration for engine RPC clients and server. */
final class EngineSecurity {
  private static final Metadata.Key<String> AUTHORIZATION = Metadata.Key.of(
      "authorization", Metadata.ASCII_STRING_MARSHALLER);
  private static final Set<String> WORKER_METHODS = Set.of(
      "RegisterWorker", "Heartbeat", "PollActivity", "CompleteActivity");
  private static final Set<String> OPERATOR_METHODS = Set.of("StartWorkflow", "GetStats");

  private EngineSecurity() {}

  static Tokens tokens() {
    boolean production = "production".equalsIgnoreCase(Db.env("APP_ENV", "development"));
    String worker = workerToken();
    String operator = operatorToken();
    if (production && (worker.length() < 32 || operator.length() < 32 || worker.equals(operator))) {
      throw new IllegalStateException("production requires distinct ENGINE_WORKER_TOKEN and ENGINE_OPERATOR_TOKEN values of at least 32 characters");
    }
    return new Tokens(worker, operator);
  }

  static String workerToken() {
    boolean production = "production".equalsIgnoreCase(Db.env("APP_ENV", "development"));
    String token = Db.env("ENGINE_WORKER_TOKEN", production ? "" : Db.env("ENGINE_API_TOKEN", "local-dev-token"));
    if (production && token.length() < 32) throw new IllegalStateException("production requires ENGINE_WORKER_TOKEN of at least 32 characters");
    return token;
  }

  static String operatorToken() {
    boolean production = "production".equalsIgnoreCase(Db.env("APP_ENV", "development"));
    String token = Db.env("ENGINE_OPERATOR_TOKEN", production ? "" : Db.env("ENGINE_API_TOKEN", "local-dev-token"));
    if (production && token.length() < 32) throw new IllegalStateException("production requires ENGINE_OPERATOR_TOKEN of at least 32 characters");
    return token;
  }

  static ServerInterceptor authentication(String workerToken, String operatorToken) {
    return new ServerInterceptor() {
      @Override
      public <ReqT, RespT> ServerCall.Listener<ReqT> interceptCall(
          ServerCall<ReqT, RespT> call, Metadata headers, ServerCallHandler<ReqT, RespT> next) {
        String fullMethod = call.getMethodDescriptor().getFullMethodName();
        // The standard gRPC health RPC reveals only service readiness and is used by the ALB target check.
        if (fullMethod.startsWith("grpc.health.v1.Health/")) return next.startCall(call, headers);
        String method = fullMethod.substring(fullMethod.lastIndexOf('/') + 1);
        String token = WORKER_METHODS.contains(method) ? workerToken
            : OPERATOR_METHODS.contains(method) ? operatorToken : null;
        String supplied = headers.get(AUTHORIZATION);
        if (token == null || !authorized(supplied, token)) {
          call.close(Status.UNAUTHENTICATED.withDescription("valid bearer token required"), new Metadata());
          return new ServerCall.Listener<>() {};
        }
        return next.startCall(call, headers);
      }
    };
  }

  static boolean authorized(String supplied, String expectedToken) {
    byte[] expected = ("Bearer " + expectedToken).getBytes(StandardCharsets.UTF_8);
    byte[] received = supplied == null ? new byte[0] : supplied.getBytes(StandardCharsets.UTF_8);
    return MessageDigest.isEqual(expected, received);
  }

  static NettyChannelBuilder channel(String host, int port) {
    NettyChannelBuilder builder = NettyChannelBuilder.forAddress(host, port);
    if (Boolean.parseBoolean(Db.env("ENGINE_TLS", "false"))) builder.useTransportSecurity();
    else builder.usePlaintext();
    return builder;
  }

  static EngineGrpc.EngineBlockingStub operatorStub(io.grpc.Channel channel) {
    return stubWithToken(channel, operatorToken());
  }

  static EngineGrpc.EngineBlockingStub workerStub(io.grpc.Channel channel) {
    return stubWithToken(channel, workerToken());
  }

  private static EngineGrpc.EngineBlockingStub stubWithToken(io.grpc.Channel channel, String token) {
    Metadata headers = new Metadata();
    headers.put(AUTHORIZATION, "Bearer " + token);
    return EngineGrpc.newBlockingStub(ClientInterceptors.intercept(
        channel, MetadataUtils.newAttachHeadersInterceptor(headers)));
  }

  static String tokenForMethod(String fullMethodName) {
    String method = fullMethodName.substring(fullMethodName.lastIndexOf('/') + 1);
    return WORKER_METHODS.contains(method) ? "worker"
        : OPERATOR_METHODS.contains(method) ? "operator" : null;
  }

  record Tokens(String workerToken, String operatorToken) {}
}
