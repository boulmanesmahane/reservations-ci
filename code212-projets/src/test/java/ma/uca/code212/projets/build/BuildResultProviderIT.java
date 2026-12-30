package ma.uca.code212.projets.build;

import au.com.dius.pact.provider.junitsupport.Provider;
import au.com.dius.pact.provider.junitsupport.State;
import au.com.dius.pact.provider.junitsupport.loader.PactFolder;
import au.com.dius.pact.provider.junit5.HttpTestTarget;
import au.com.dius.pact.provider.junit5.PactVerificationContext;
import au.com.dius.pact.provider.junit5.PactVerificationInvocationContextProvider;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import ma.uca.code212.projets.domain.BuildResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.TestTemplate;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.junit.jupiter.api.Assertions.assertTrue;

@Provider("simulated-build-api")
@PactFolder("target/pacts")
class BuildResultProviderIT {
    private static final Path CONTRACT = Path.of("target", "pacts", "code212-projets-simulated-build-api.json");

    private SimulatedBuildApi provider;

    @BeforeAll
    static void requireConsumerContract() {
        assertTrue(Files.isRegularFile(CONTRACT) && Files.isReadable(CONTRACT),
            () -> "Contrat Pact consommateur absent ou illisible : " + CONTRACT);
    }

    @BeforeEach
    void startProvider(PactVerificationContext context) throws IOException {
        provider = new SimulatedBuildApi();
        context.setTarget(new HttpTestTarget("127.0.0.1", provider.port(), "/"));
    }

    @AfterEach
    void stopProvider() {
        if (provider != null) {
            provider.close();
        }
    }

    @State("a successful build exists")
    public void registerSuccessfulBuild() {
        provider.addBuild(new BuildResult("a".repeat(40), 3_000_000_001L, true));
    }

    @State("a failed build exists")
    public void registerFailedBuild() {
        provider.addBuild(new BuildResult("b".repeat(40), 3_000_000_002L, false));
    }

    @TestTemplate
    @ExtendWith(PactVerificationInvocationContextProvider.class)
    void verifiesProviderInteraction(PactVerificationContext context) {
        context.verifyInteraction();
    }
}
