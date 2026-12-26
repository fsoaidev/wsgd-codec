/* The library in its environment. See docs/requirements/context.md. */
package WsgdContext {
    private import WsgdInterfaces::*;
    private import WsgdStructure::*;

    /* Actors */
    part def <'ACT-01'> ApplicationDeveloper { doc /* Integrates the library, sets limits and options. */ }
    part def <'ACT-02'> DescriptionAuthor { doc /* Writes and corrects descriptions. */ }
    part def <'ACT-03'> HostApplication {
        doc /* Calls the library at run time. */
        port loading : ~LoadPort;
        port decoding : ~DecodePort;
        port encoding : ~EncodePort;
        port messages : MessagePort;
    }
    part def <'ACT-04'> DescriptionSource {
        doc /* Supplies description text and included files. */
        port text : ~SourcePort;
    }
    part def <'ACT-05'> RemotePeer {
        doc /* Produces or consumes the binary messages. */
        port messages : ~MessagePort;
    }
    part def HostEnvironment {
        doc /* Environment variables of the host. */
        port variables : ~EnvironmentPort;
    }
    port def MessagePort { inout item content : MessageBuffer; }

    part systemContext {
        part codec : WsgdCodec;
        part host : HostApplication;
        part descriptions : DescriptionSource;
        part peer : RemotePeer[0..*];
        part environment : HostEnvironment;

        interface host.loading to codec.loading;
        interface host.decoding to codec.decoding;
        interface host.encoding to codec.encoding;
        interface descriptions.text to codec.source;
        interface environment.variables to codec.environment;
        interface host.messages to peer.messages;
    }
}
