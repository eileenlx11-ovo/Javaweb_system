package edu.demo.controller;

import com.google.gson.JsonObject;
import edu.demo.model.*;
import jakarta.servlet.http.HttpServletRequest;
import java.lang.reflect.Proxy;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class HttpContractTest {
    private final Course course = new Course("C001",1,"应用开发","G","T","教师",3,10,4,
            "专业",2,3,4,"教室","说明","考核","课本","联系");

    @Test void courseViewsKeepTheirOriginalFields() {
        var common = Set.of("id","name","courseGroup","teacherId","teacher","credits","capacity",
                "minStudents","enrolledCount","remainingSeats","waitlistCount","category","day",
                "startPeriod","endPeriod","location","description","gradingPolicy","textbook","contactInfo",
                "selected","favorited","inDraft","watchSeat","waitlisted","planType","completed","full",
                "available","reason");
        assertEquals(common, json(CourseView.summary(course, 3, 0)).keySet());
        var favorite = new FavoriteRecord("S","C001",true,false,0);
        var state = new CourseView.StudentState(false, favorite, false, "必修", false, new SelectionDecision(SelectionDecision.Code.COURSE_FULL, "已满"), true);
        var student = json(CourseView.of(course,10,2,state,null,null));
        assertTrue(student.get("canWait").getAsBoolean());
        assertEquals(0, student.get("remainingSeats").getAsInt());
        assertTrue(student.get("inDraft").getAsBoolean());
        assertFalse(student.get("available").getAsBoolean());
        student.remove("canWait");
        assertEquals("COURSE_FULL", student.remove("reasonCode").getAsString());
        assertEquals(common, student.keySet());
        var teacher = json(CourseView.of(course,1,0,null,true,null));
        assertTrue(teacher.remove("underMinimum").getAsBoolean());
        assertEquals(common, teacher.keySet());
        var detail = json(CourseView.of(course,1,0,null,null,List.of()));
        assertTrue(detail.remove("announcements").getAsJsonArray().isEmpty());
        assertEquals(common, detail.keySet());
    }

    private JsonObject json(CourseView view) {
        return HttpJson.JSON.toJsonTree(view).getAsJsonObject();
    }

    @Test void originMustMatchSchemeHostAndEffectivePort() {
        for (int port : List.of(443,8443)) {
            var request = (HttpServletRequest) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{HttpServletRequest.class}, (proxy, method, args) -> switch (method.getName()) {
                        case "getScheme" -> "https";
                        case "getServerName" -> "school.example";
                        case "getServerPort" -> port;
                        default -> throw new AssertionError(method);
                    });
            assertTrue(CorsFilter.sameOrigin(request, "https://school.example:" + port));
            assertEquals(port == 443, CorsFilter.sameOrigin(request, "https://school.example"));
            assertFalse(CorsFilter.sameOrigin(request, "http://school.example:" + port));
            assertFalse(CorsFilter.sameOrigin(request, "https://school.example.evil:" + port));
        }
    }
}
