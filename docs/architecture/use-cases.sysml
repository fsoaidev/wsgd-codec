/* Use cases of the library. */
package WsgdUseCases {
    private import WsgdStructure::*;
    private import WsgdContext::*;

    use case def <'UC-01'> LoadDescription {
        subject codec : WsgdCodec;
        actor host : HostApplication;
        actor source : DescriptionSource;
        objective { doc /* Obtain a checked description that can be reused, or a located error. */ }
    }
    use case def <'UC-02'> DecodeMessage {
        subject codec : WsgdCodec;
        actor host : HostApplication;
        objective { doc /* Turn the bytes of one message into a value map. */ }
    }
    use case def <'UC-03'> EncodeMessage {
        subject codec : WsgdCodec;
        actor host : HostApplication;
        objective { doc /* Turn a value map into the bytes of one message, lengths included. */ }
    }
    use case def <'UC-04'> ConfigureCodec {
        subject codec : WsgdCodec;
        actor developer : ApplicationDeveloper;
        objective { doc /* Set the charset, the limits and the allowed environment names. */ }
    }
    use case def <'UC-05'> CorrectDescription {
        subject codec : WsgdCodec;
        actor author : DescriptionAuthor;
        objective { doc /* Find and correct a fault from its code and location. */ }
        include use case loading : LoadDescription;
    }
}
