package mini.temporal.grpc;

import static io.grpc.MethodDescriptor.generateFullMethodName;

/**
 */
@javax.annotation.Generated(
    value = "by gRPC proto compiler (version 1.65.1)",
    comments = "Source: engine.proto")
@io.grpc.stub.annotations.GrpcGenerated
public final class EngineGrpc {

  private EngineGrpc() {}

  public static final java.lang.String SERVICE_NAME = "minitemporal.Engine";

  // Static method descriptors that strictly reflect the proto.
  private static volatile io.grpc.MethodDescriptor<mini.temporal.grpc.RegisterWorkerRequest,
      mini.temporal.grpc.RegisterWorkerResponse> getRegisterWorkerMethod;

  @io.grpc.stub.annotations.RpcMethod(
      fullMethodName = SERVICE_NAME + '/' + "RegisterWorker",
      requestType = mini.temporal.grpc.RegisterWorkerRequest.class,
      responseType = mini.temporal.grpc.RegisterWorkerResponse.class,
      methodType = io.grpc.MethodDescriptor.MethodType.UNARY)
  public static io.grpc.MethodDescriptor<mini.temporal.grpc.RegisterWorkerRequest,
      mini.temporal.grpc.RegisterWorkerResponse> getRegisterWorkerMethod() {
    io.grpc.MethodDescriptor<mini.temporal.grpc.RegisterWorkerRequest, mini.temporal.grpc.RegisterWorkerResponse> getRegisterWorkerMethod;
    if ((getRegisterWorkerMethod = EngineGrpc.getRegisterWorkerMethod) == null) {
      synchronized (EngineGrpc.class) {
        if ((getRegisterWorkerMethod = EngineGrpc.getRegisterWorkerMethod) == null) {
          EngineGrpc.getRegisterWorkerMethod = getRegisterWorkerMethod =
              io.grpc.MethodDescriptor.<mini.temporal.grpc.RegisterWorkerRequest, mini.temporal.grpc.RegisterWorkerResponse>newBuilder()
              .setType(io.grpc.MethodDescriptor.MethodType.UNARY)
              .setFullMethodName(generateFullMethodName(SERVICE_NAME, "RegisterWorker"))
              .setSampledToLocalTracing(true)
              .setRequestMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  mini.temporal.grpc.RegisterWorkerRequest.getDefaultInstance()))
              .setResponseMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  mini.temporal.grpc.RegisterWorkerResponse.getDefaultInstance()))
              .setSchemaDescriptor(new EngineMethodDescriptorSupplier("RegisterWorker"))
              .build();
        }
      }
    }
    return getRegisterWorkerMethod;
  }

  private static volatile io.grpc.MethodDescriptor<mini.temporal.grpc.HeartbeatRequest,
      mini.temporal.grpc.HeartbeatResponse> getHeartbeatMethod;

  @io.grpc.stub.annotations.RpcMethod(
      fullMethodName = SERVICE_NAME + '/' + "Heartbeat",
      requestType = mini.temporal.grpc.HeartbeatRequest.class,
      responseType = mini.temporal.grpc.HeartbeatResponse.class,
      methodType = io.grpc.MethodDescriptor.MethodType.UNARY)
  public static io.grpc.MethodDescriptor<mini.temporal.grpc.HeartbeatRequest,
      mini.temporal.grpc.HeartbeatResponse> getHeartbeatMethod() {
    io.grpc.MethodDescriptor<mini.temporal.grpc.HeartbeatRequest, mini.temporal.grpc.HeartbeatResponse> getHeartbeatMethod;
    if ((getHeartbeatMethod = EngineGrpc.getHeartbeatMethod) == null) {
      synchronized (EngineGrpc.class) {
        if ((getHeartbeatMethod = EngineGrpc.getHeartbeatMethod) == null) {
          EngineGrpc.getHeartbeatMethod = getHeartbeatMethod =
              io.grpc.MethodDescriptor.<mini.temporal.grpc.HeartbeatRequest, mini.temporal.grpc.HeartbeatResponse>newBuilder()
              .setType(io.grpc.MethodDescriptor.MethodType.UNARY)
              .setFullMethodName(generateFullMethodName(SERVICE_NAME, "Heartbeat"))
              .setSampledToLocalTracing(true)
              .setRequestMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  mini.temporal.grpc.HeartbeatRequest.getDefaultInstance()))
              .setResponseMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  mini.temporal.grpc.HeartbeatResponse.getDefaultInstance()))
              .setSchemaDescriptor(new EngineMethodDescriptorSupplier("Heartbeat"))
              .build();
        }
      }
    }
    return getHeartbeatMethod;
  }

  private static volatile io.grpc.MethodDescriptor<mini.temporal.grpc.StartWorkflowRequest,
      mini.temporal.grpc.StartWorkflowResponse> getStartWorkflowMethod;

  @io.grpc.stub.annotations.RpcMethod(
      fullMethodName = SERVICE_NAME + '/' + "StartWorkflow",
      requestType = mini.temporal.grpc.StartWorkflowRequest.class,
      responseType = mini.temporal.grpc.StartWorkflowResponse.class,
      methodType = io.grpc.MethodDescriptor.MethodType.UNARY)
  public static io.grpc.MethodDescriptor<mini.temporal.grpc.StartWorkflowRequest,
      mini.temporal.grpc.StartWorkflowResponse> getStartWorkflowMethod() {
    io.grpc.MethodDescriptor<mini.temporal.grpc.StartWorkflowRequest, mini.temporal.grpc.StartWorkflowResponse> getStartWorkflowMethod;
    if ((getStartWorkflowMethod = EngineGrpc.getStartWorkflowMethod) == null) {
      synchronized (EngineGrpc.class) {
        if ((getStartWorkflowMethod = EngineGrpc.getStartWorkflowMethod) == null) {
          EngineGrpc.getStartWorkflowMethod = getStartWorkflowMethod =
              io.grpc.MethodDescriptor.<mini.temporal.grpc.StartWorkflowRequest, mini.temporal.grpc.StartWorkflowResponse>newBuilder()
              .setType(io.grpc.MethodDescriptor.MethodType.UNARY)
              .setFullMethodName(generateFullMethodName(SERVICE_NAME, "StartWorkflow"))
              .setSampledToLocalTracing(true)
              .setRequestMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  mini.temporal.grpc.StartWorkflowRequest.getDefaultInstance()))
              .setResponseMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  mini.temporal.grpc.StartWorkflowResponse.getDefaultInstance()))
              .setSchemaDescriptor(new EngineMethodDescriptorSupplier("StartWorkflow"))
              .build();
        }
      }
    }
    return getStartWorkflowMethod;
  }

  private static volatile io.grpc.MethodDescriptor<mini.temporal.grpc.PollActivityRequest,
      mini.temporal.grpc.PollActivityResponse> getPollActivityMethod;

  @io.grpc.stub.annotations.RpcMethod(
      fullMethodName = SERVICE_NAME + '/' + "PollActivity",
      requestType = mini.temporal.grpc.PollActivityRequest.class,
      responseType = mini.temporal.grpc.PollActivityResponse.class,
      methodType = io.grpc.MethodDescriptor.MethodType.UNARY)
  public static io.grpc.MethodDescriptor<mini.temporal.grpc.PollActivityRequest,
      mini.temporal.grpc.PollActivityResponse> getPollActivityMethod() {
    io.grpc.MethodDescriptor<mini.temporal.grpc.PollActivityRequest, mini.temporal.grpc.PollActivityResponse> getPollActivityMethod;
    if ((getPollActivityMethod = EngineGrpc.getPollActivityMethod) == null) {
      synchronized (EngineGrpc.class) {
        if ((getPollActivityMethod = EngineGrpc.getPollActivityMethod) == null) {
          EngineGrpc.getPollActivityMethod = getPollActivityMethod =
              io.grpc.MethodDescriptor.<mini.temporal.grpc.PollActivityRequest, mini.temporal.grpc.PollActivityResponse>newBuilder()
              .setType(io.grpc.MethodDescriptor.MethodType.UNARY)
              .setFullMethodName(generateFullMethodName(SERVICE_NAME, "PollActivity"))
              .setSampledToLocalTracing(true)
              .setRequestMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  mini.temporal.grpc.PollActivityRequest.getDefaultInstance()))
              .setResponseMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  mini.temporal.grpc.PollActivityResponse.getDefaultInstance()))
              .setSchemaDescriptor(new EngineMethodDescriptorSupplier("PollActivity"))
              .build();
        }
      }
    }
    return getPollActivityMethod;
  }

  private static volatile io.grpc.MethodDescriptor<mini.temporal.grpc.CompleteActivityRequest,
      mini.temporal.grpc.CompleteActivityResponse> getCompleteActivityMethod;

  @io.grpc.stub.annotations.RpcMethod(
      fullMethodName = SERVICE_NAME + '/' + "CompleteActivity",
      requestType = mini.temporal.grpc.CompleteActivityRequest.class,
      responseType = mini.temporal.grpc.CompleteActivityResponse.class,
      methodType = io.grpc.MethodDescriptor.MethodType.UNARY)
  public static io.grpc.MethodDescriptor<mini.temporal.grpc.CompleteActivityRequest,
      mini.temporal.grpc.CompleteActivityResponse> getCompleteActivityMethod() {
    io.grpc.MethodDescriptor<mini.temporal.grpc.CompleteActivityRequest, mini.temporal.grpc.CompleteActivityResponse> getCompleteActivityMethod;
    if ((getCompleteActivityMethod = EngineGrpc.getCompleteActivityMethod) == null) {
      synchronized (EngineGrpc.class) {
        if ((getCompleteActivityMethod = EngineGrpc.getCompleteActivityMethod) == null) {
          EngineGrpc.getCompleteActivityMethod = getCompleteActivityMethod =
              io.grpc.MethodDescriptor.<mini.temporal.grpc.CompleteActivityRequest, mini.temporal.grpc.CompleteActivityResponse>newBuilder()
              .setType(io.grpc.MethodDescriptor.MethodType.UNARY)
              .setFullMethodName(generateFullMethodName(SERVICE_NAME, "CompleteActivity"))
              .setSampledToLocalTracing(true)
              .setRequestMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  mini.temporal.grpc.CompleteActivityRequest.getDefaultInstance()))
              .setResponseMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  mini.temporal.grpc.CompleteActivityResponse.getDefaultInstance()))
              .setSchemaDescriptor(new EngineMethodDescriptorSupplier("CompleteActivity"))
              .build();
        }
      }
    }
    return getCompleteActivityMethod;
  }

  private static volatile io.grpc.MethodDescriptor<mini.temporal.grpc.StatsRequest,
      mini.temporal.grpc.StatsResponse> getGetStatsMethod;

  @io.grpc.stub.annotations.RpcMethod(
      fullMethodName = SERVICE_NAME + '/' + "GetStats",
      requestType = mini.temporal.grpc.StatsRequest.class,
      responseType = mini.temporal.grpc.StatsResponse.class,
      methodType = io.grpc.MethodDescriptor.MethodType.UNARY)
  public static io.grpc.MethodDescriptor<mini.temporal.grpc.StatsRequest,
      mini.temporal.grpc.StatsResponse> getGetStatsMethod() {
    io.grpc.MethodDescriptor<mini.temporal.grpc.StatsRequest, mini.temporal.grpc.StatsResponse> getGetStatsMethod;
    if ((getGetStatsMethod = EngineGrpc.getGetStatsMethod) == null) {
      synchronized (EngineGrpc.class) {
        if ((getGetStatsMethod = EngineGrpc.getGetStatsMethod) == null) {
          EngineGrpc.getGetStatsMethod = getGetStatsMethod =
              io.grpc.MethodDescriptor.<mini.temporal.grpc.StatsRequest, mini.temporal.grpc.StatsResponse>newBuilder()
              .setType(io.grpc.MethodDescriptor.MethodType.UNARY)
              .setFullMethodName(generateFullMethodName(SERVICE_NAME, "GetStats"))
              .setSampledToLocalTracing(true)
              .setRequestMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  mini.temporal.grpc.StatsRequest.getDefaultInstance()))
              .setResponseMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  mini.temporal.grpc.StatsResponse.getDefaultInstance()))
              .setSchemaDescriptor(new EngineMethodDescriptorSupplier("GetStats"))
              .build();
        }
      }
    }
    return getGetStatsMethod;
  }

  /**
   * Creates a new async stub that supports all call types for the service
   */
  public static EngineStub newStub(io.grpc.Channel channel) {
    io.grpc.stub.AbstractStub.StubFactory<EngineStub> factory =
      new io.grpc.stub.AbstractStub.StubFactory<EngineStub>() {
        @java.lang.Override
        public EngineStub newStub(io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
          return new EngineStub(channel, callOptions);
        }
      };
    return EngineStub.newStub(factory, channel);
  }

  /**
   * Creates a new blocking-style stub that supports unary and streaming output calls on the service
   */
  public static EngineBlockingStub newBlockingStub(
      io.grpc.Channel channel) {
    io.grpc.stub.AbstractStub.StubFactory<EngineBlockingStub> factory =
      new io.grpc.stub.AbstractStub.StubFactory<EngineBlockingStub>() {
        @java.lang.Override
        public EngineBlockingStub newStub(io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
          return new EngineBlockingStub(channel, callOptions);
        }
      };
    return EngineBlockingStub.newStub(factory, channel);
  }

  /**
   * Creates a new ListenableFuture-style stub that supports unary calls on the service
   */
  public static EngineFutureStub newFutureStub(
      io.grpc.Channel channel) {
    io.grpc.stub.AbstractStub.StubFactory<EngineFutureStub> factory =
      new io.grpc.stub.AbstractStub.StubFactory<EngineFutureStub>() {
        @java.lang.Override
        public EngineFutureStub newStub(io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
          return new EngineFutureStub(channel, callOptions);
        }
      };
    return EngineFutureStub.newStub(factory, channel);
  }

  /**
   */
  public interface AsyncService {

    /**
     */
    default void registerWorker(mini.temporal.grpc.RegisterWorkerRequest request,
        io.grpc.stub.StreamObserver<mini.temporal.grpc.RegisterWorkerResponse> responseObserver) {
      io.grpc.stub.ServerCalls.asyncUnimplementedUnaryCall(getRegisterWorkerMethod(), responseObserver);
    }

    /**
     */
    default void heartbeat(mini.temporal.grpc.HeartbeatRequest request,
        io.grpc.stub.StreamObserver<mini.temporal.grpc.HeartbeatResponse> responseObserver) {
      io.grpc.stub.ServerCalls.asyncUnimplementedUnaryCall(getHeartbeatMethod(), responseObserver);
    }

    /**
     */
    default void startWorkflow(mini.temporal.grpc.StartWorkflowRequest request,
        io.grpc.stub.StreamObserver<mini.temporal.grpc.StartWorkflowResponse> responseObserver) {
      io.grpc.stub.ServerCalls.asyncUnimplementedUnaryCall(getStartWorkflowMethod(), responseObserver);
    }

    /**
     */
    default void pollActivity(mini.temporal.grpc.PollActivityRequest request,
        io.grpc.stub.StreamObserver<mini.temporal.grpc.PollActivityResponse> responseObserver) {
      io.grpc.stub.ServerCalls.asyncUnimplementedUnaryCall(getPollActivityMethod(), responseObserver);
    }

    /**
     */
    default void completeActivity(mini.temporal.grpc.CompleteActivityRequest request,
        io.grpc.stub.StreamObserver<mini.temporal.grpc.CompleteActivityResponse> responseObserver) {
      io.grpc.stub.ServerCalls.asyncUnimplementedUnaryCall(getCompleteActivityMethod(), responseObserver);
    }

    /**
     */
    default void getStats(mini.temporal.grpc.StatsRequest request,
        io.grpc.stub.StreamObserver<mini.temporal.grpc.StatsResponse> responseObserver) {
      io.grpc.stub.ServerCalls.asyncUnimplementedUnaryCall(getGetStatsMethod(), responseObserver);
    }
  }

  /**
   * Base class for the server implementation of the service Engine.
   */
  public static abstract class EngineImplBase
      implements io.grpc.BindableService, AsyncService {

    @java.lang.Override public final io.grpc.ServerServiceDefinition bindService() {
      return EngineGrpc.bindService(this);
    }
  }

  /**
   * A stub to allow clients to do asynchronous rpc calls to service Engine.
   */
  public static final class EngineStub
      extends io.grpc.stub.AbstractAsyncStub<EngineStub> {
    private EngineStub(
        io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
      super(channel, callOptions);
    }

    @java.lang.Override
    protected EngineStub build(
        io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
      return new EngineStub(channel, callOptions);
    }

    /**
     */
    public void registerWorker(mini.temporal.grpc.RegisterWorkerRequest request,
        io.grpc.stub.StreamObserver<mini.temporal.grpc.RegisterWorkerResponse> responseObserver) {
      io.grpc.stub.ClientCalls.asyncUnaryCall(
          getChannel().newCall(getRegisterWorkerMethod(), getCallOptions()), request, responseObserver);
    }

    /**
     */
    public void heartbeat(mini.temporal.grpc.HeartbeatRequest request,
        io.grpc.stub.StreamObserver<mini.temporal.grpc.HeartbeatResponse> responseObserver) {
      io.grpc.stub.ClientCalls.asyncUnaryCall(
          getChannel().newCall(getHeartbeatMethod(), getCallOptions()), request, responseObserver);
    }

    /**
     */
    public void startWorkflow(mini.temporal.grpc.StartWorkflowRequest request,
        io.grpc.stub.StreamObserver<mini.temporal.grpc.StartWorkflowResponse> responseObserver) {
      io.grpc.stub.ClientCalls.asyncUnaryCall(
          getChannel().newCall(getStartWorkflowMethod(), getCallOptions()), request, responseObserver);
    }

    /**
     */
    public void pollActivity(mini.temporal.grpc.PollActivityRequest request,
        io.grpc.stub.StreamObserver<mini.temporal.grpc.PollActivityResponse> responseObserver) {
      io.grpc.stub.ClientCalls.asyncUnaryCall(
          getChannel().newCall(getPollActivityMethod(), getCallOptions()), request, responseObserver);
    }

    /**
     */
    public void completeActivity(mini.temporal.grpc.CompleteActivityRequest request,
        io.grpc.stub.StreamObserver<mini.temporal.grpc.CompleteActivityResponse> responseObserver) {
      io.grpc.stub.ClientCalls.asyncUnaryCall(
          getChannel().newCall(getCompleteActivityMethod(), getCallOptions()), request, responseObserver);
    }

    /**
     */
    public void getStats(mini.temporal.grpc.StatsRequest request,
        io.grpc.stub.StreamObserver<mini.temporal.grpc.StatsResponse> responseObserver) {
      io.grpc.stub.ClientCalls.asyncUnaryCall(
          getChannel().newCall(getGetStatsMethod(), getCallOptions()), request, responseObserver);
    }
  }

  /**
   * A stub to allow clients to do synchronous rpc calls to service Engine.
   */
  public static final class EngineBlockingStub
      extends io.grpc.stub.AbstractBlockingStub<EngineBlockingStub> {
    private EngineBlockingStub(
        io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
      super(channel, callOptions);
    }

    @java.lang.Override
    protected EngineBlockingStub build(
        io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
      return new EngineBlockingStub(channel, callOptions);
    }

    /**
     */
    public mini.temporal.grpc.RegisterWorkerResponse registerWorker(mini.temporal.grpc.RegisterWorkerRequest request) {
      return io.grpc.stub.ClientCalls.blockingUnaryCall(
          getChannel(), getRegisterWorkerMethod(), getCallOptions(), request);
    }

    /**
     */
    public mini.temporal.grpc.HeartbeatResponse heartbeat(mini.temporal.grpc.HeartbeatRequest request) {
      return io.grpc.stub.ClientCalls.blockingUnaryCall(
          getChannel(), getHeartbeatMethod(), getCallOptions(), request);
    }

    /**
     */
    public mini.temporal.grpc.StartWorkflowResponse startWorkflow(mini.temporal.grpc.StartWorkflowRequest request) {
      return io.grpc.stub.ClientCalls.blockingUnaryCall(
          getChannel(), getStartWorkflowMethod(), getCallOptions(), request);
    }

    /**
     */
    public mini.temporal.grpc.PollActivityResponse pollActivity(mini.temporal.grpc.PollActivityRequest request) {
      return io.grpc.stub.ClientCalls.blockingUnaryCall(
          getChannel(), getPollActivityMethod(), getCallOptions(), request);
    }

    /**
     */
    public mini.temporal.grpc.CompleteActivityResponse completeActivity(mini.temporal.grpc.CompleteActivityRequest request) {
      return io.grpc.stub.ClientCalls.blockingUnaryCall(
          getChannel(), getCompleteActivityMethod(), getCallOptions(), request);
    }

    /**
     */
    public mini.temporal.grpc.StatsResponse getStats(mini.temporal.grpc.StatsRequest request) {
      return io.grpc.stub.ClientCalls.blockingUnaryCall(
          getChannel(), getGetStatsMethod(), getCallOptions(), request);
    }
  }

  /**
   * A stub to allow clients to do ListenableFuture-style rpc calls to service Engine.
   */
  public static final class EngineFutureStub
      extends io.grpc.stub.AbstractFutureStub<EngineFutureStub> {
    private EngineFutureStub(
        io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
      super(channel, callOptions);
    }

    @java.lang.Override
    protected EngineFutureStub build(
        io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
      return new EngineFutureStub(channel, callOptions);
    }

    /**
     */
    public com.google.common.util.concurrent.ListenableFuture<mini.temporal.grpc.RegisterWorkerResponse> registerWorker(
        mini.temporal.grpc.RegisterWorkerRequest request) {
      return io.grpc.stub.ClientCalls.futureUnaryCall(
          getChannel().newCall(getRegisterWorkerMethod(), getCallOptions()), request);
    }

    /**
     */
    public com.google.common.util.concurrent.ListenableFuture<mini.temporal.grpc.HeartbeatResponse> heartbeat(
        mini.temporal.grpc.HeartbeatRequest request) {
      return io.grpc.stub.ClientCalls.futureUnaryCall(
          getChannel().newCall(getHeartbeatMethod(), getCallOptions()), request);
    }

    /**
     */
    public com.google.common.util.concurrent.ListenableFuture<mini.temporal.grpc.StartWorkflowResponse> startWorkflow(
        mini.temporal.grpc.StartWorkflowRequest request) {
      return io.grpc.stub.ClientCalls.futureUnaryCall(
          getChannel().newCall(getStartWorkflowMethod(), getCallOptions()), request);
    }

    /**
     */
    public com.google.common.util.concurrent.ListenableFuture<mini.temporal.grpc.PollActivityResponse> pollActivity(
        mini.temporal.grpc.PollActivityRequest request) {
      return io.grpc.stub.ClientCalls.futureUnaryCall(
          getChannel().newCall(getPollActivityMethod(), getCallOptions()), request);
    }

    /**
     */
    public com.google.common.util.concurrent.ListenableFuture<mini.temporal.grpc.CompleteActivityResponse> completeActivity(
        mini.temporal.grpc.CompleteActivityRequest request) {
      return io.grpc.stub.ClientCalls.futureUnaryCall(
          getChannel().newCall(getCompleteActivityMethod(), getCallOptions()), request);
    }

    /**
     */
    public com.google.common.util.concurrent.ListenableFuture<mini.temporal.grpc.StatsResponse> getStats(
        mini.temporal.grpc.StatsRequest request) {
      return io.grpc.stub.ClientCalls.futureUnaryCall(
          getChannel().newCall(getGetStatsMethod(), getCallOptions()), request);
    }
  }

  private static final int METHODID_REGISTER_WORKER = 0;
  private static final int METHODID_HEARTBEAT = 1;
  private static final int METHODID_START_WORKFLOW = 2;
  private static final int METHODID_POLL_ACTIVITY = 3;
  private static final int METHODID_COMPLETE_ACTIVITY = 4;
  private static final int METHODID_GET_STATS = 5;

  private static final class MethodHandlers<Req, Resp> implements
      io.grpc.stub.ServerCalls.UnaryMethod<Req, Resp>,
      io.grpc.stub.ServerCalls.ServerStreamingMethod<Req, Resp>,
      io.grpc.stub.ServerCalls.ClientStreamingMethod<Req, Resp>,
      io.grpc.stub.ServerCalls.BidiStreamingMethod<Req, Resp> {
    private final AsyncService serviceImpl;
    private final int methodId;

    MethodHandlers(AsyncService serviceImpl, int methodId) {
      this.serviceImpl = serviceImpl;
      this.methodId = methodId;
    }

    @java.lang.Override
    @java.lang.SuppressWarnings("unchecked")
    public void invoke(Req request, io.grpc.stub.StreamObserver<Resp> responseObserver) {
      switch (methodId) {
        case METHODID_REGISTER_WORKER:
          serviceImpl.registerWorker((mini.temporal.grpc.RegisterWorkerRequest) request,
              (io.grpc.stub.StreamObserver<mini.temporal.grpc.RegisterWorkerResponse>) responseObserver);
          break;
        case METHODID_HEARTBEAT:
          serviceImpl.heartbeat((mini.temporal.grpc.HeartbeatRequest) request,
              (io.grpc.stub.StreamObserver<mini.temporal.grpc.HeartbeatResponse>) responseObserver);
          break;
        case METHODID_START_WORKFLOW:
          serviceImpl.startWorkflow((mini.temporal.grpc.StartWorkflowRequest) request,
              (io.grpc.stub.StreamObserver<mini.temporal.grpc.StartWorkflowResponse>) responseObserver);
          break;
        case METHODID_POLL_ACTIVITY:
          serviceImpl.pollActivity((mini.temporal.grpc.PollActivityRequest) request,
              (io.grpc.stub.StreamObserver<mini.temporal.grpc.PollActivityResponse>) responseObserver);
          break;
        case METHODID_COMPLETE_ACTIVITY:
          serviceImpl.completeActivity((mini.temporal.grpc.CompleteActivityRequest) request,
              (io.grpc.stub.StreamObserver<mini.temporal.grpc.CompleteActivityResponse>) responseObserver);
          break;
        case METHODID_GET_STATS:
          serviceImpl.getStats((mini.temporal.grpc.StatsRequest) request,
              (io.grpc.stub.StreamObserver<mini.temporal.grpc.StatsResponse>) responseObserver);
          break;
        default:
          throw new AssertionError();
      }
    }

    @java.lang.Override
    @java.lang.SuppressWarnings("unchecked")
    public io.grpc.stub.StreamObserver<Req> invoke(
        io.grpc.stub.StreamObserver<Resp> responseObserver) {
      switch (methodId) {
        default:
          throw new AssertionError();
      }
    }
  }

  public static final io.grpc.ServerServiceDefinition bindService(AsyncService service) {
    return io.grpc.ServerServiceDefinition.builder(getServiceDescriptor())
        .addMethod(
          getRegisterWorkerMethod(),
          io.grpc.stub.ServerCalls.asyncUnaryCall(
            new MethodHandlers<
              mini.temporal.grpc.RegisterWorkerRequest,
              mini.temporal.grpc.RegisterWorkerResponse>(
                service, METHODID_REGISTER_WORKER)))
        .addMethod(
          getHeartbeatMethod(),
          io.grpc.stub.ServerCalls.asyncUnaryCall(
            new MethodHandlers<
              mini.temporal.grpc.HeartbeatRequest,
              mini.temporal.grpc.HeartbeatResponse>(
                service, METHODID_HEARTBEAT)))
        .addMethod(
          getStartWorkflowMethod(),
          io.grpc.stub.ServerCalls.asyncUnaryCall(
            new MethodHandlers<
              mini.temporal.grpc.StartWorkflowRequest,
              mini.temporal.grpc.StartWorkflowResponse>(
                service, METHODID_START_WORKFLOW)))
        .addMethod(
          getPollActivityMethod(),
          io.grpc.stub.ServerCalls.asyncUnaryCall(
            new MethodHandlers<
              mini.temporal.grpc.PollActivityRequest,
              mini.temporal.grpc.PollActivityResponse>(
                service, METHODID_POLL_ACTIVITY)))
        .addMethod(
          getCompleteActivityMethod(),
          io.grpc.stub.ServerCalls.asyncUnaryCall(
            new MethodHandlers<
              mini.temporal.grpc.CompleteActivityRequest,
              mini.temporal.grpc.CompleteActivityResponse>(
                service, METHODID_COMPLETE_ACTIVITY)))
        .addMethod(
          getGetStatsMethod(),
          io.grpc.stub.ServerCalls.asyncUnaryCall(
            new MethodHandlers<
              mini.temporal.grpc.StatsRequest,
              mini.temporal.grpc.StatsResponse>(
                service, METHODID_GET_STATS)))
        .build();
  }

  private static abstract class EngineBaseDescriptorSupplier
      implements io.grpc.protobuf.ProtoFileDescriptorSupplier, io.grpc.protobuf.ProtoServiceDescriptorSupplier {
    EngineBaseDescriptorSupplier() {}

    @java.lang.Override
    public com.google.protobuf.Descriptors.FileDescriptor getFileDescriptor() {
      return mini.temporal.grpc.EngineProto.getDescriptor();
    }

    @java.lang.Override
    public com.google.protobuf.Descriptors.ServiceDescriptor getServiceDescriptor() {
      return getFileDescriptor().findServiceByName("Engine");
    }
  }

  private static final class EngineFileDescriptorSupplier
      extends EngineBaseDescriptorSupplier {
    EngineFileDescriptorSupplier() {}
  }

  private static final class EngineMethodDescriptorSupplier
      extends EngineBaseDescriptorSupplier
      implements io.grpc.protobuf.ProtoMethodDescriptorSupplier {
    private final java.lang.String methodName;

    EngineMethodDescriptorSupplier(java.lang.String methodName) {
      this.methodName = methodName;
    }

    @java.lang.Override
    public com.google.protobuf.Descriptors.MethodDescriptor getMethodDescriptor() {
      return getServiceDescriptor().findMethodByName(methodName);
    }
  }

  private static volatile io.grpc.ServiceDescriptor serviceDescriptor;

  public static io.grpc.ServiceDescriptor getServiceDescriptor() {
    io.grpc.ServiceDescriptor result = serviceDescriptor;
    if (result == null) {
      synchronized (EngineGrpc.class) {
        result = serviceDescriptor;
        if (result == null) {
          serviceDescriptor = result = io.grpc.ServiceDescriptor.newBuilder(SERVICE_NAME)
              .setSchemaDescriptor(new EngineFileDescriptorSupplier())
              .addMethod(getRegisterWorkerMethod())
              .addMethod(getHeartbeatMethod())
              .addMethod(getStartWorkflowMethod())
              .addMethod(getPollActivityMethod())
              .addMethod(getCompleteActivityMethod())
              .addMethod(getGetStatsMethod())
              .build();
        }
      }
    }
    return result;
  }
}
