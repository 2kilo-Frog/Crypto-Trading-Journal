package com.example.InternetDB_system.controller;

import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.boot.web.servlet.error.ErrorController;
import org.springframework.stereotype.Controller;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.time.LocalDateTime;

@Controller
public class CommonController implements ErrorController {

    private static final String UPLOAD_DIR = "./upload/md/";
    private final AtomicLong idCounter;
    private final JdbcTemplate jdbcTemplate;
    private static final String PATH = "/error";

    public CommonController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
        // 데이터베이스에서 가장 큰 fileid를 찾아 idCounter를 초기화
        String maxIdSql = "SELECT MAX(fileid) FROM journal";
        Long maxId = jdbcTemplate.queryForObject(maxIdSql, Long.class);
        this.idCounter = new AtomicLong(maxId != null ? maxId : 0);

        try {
            Files.createDirectories(Paths.get(UPLOAD_DIR));
        } catch (IOException e) {
            throw new RuntimeException("Could not create or access upload directory!", e);
        }
    }

    // DTOs
    record FileContent(String content) {
    }

    // 사용자 관련 DTOs
    record RegisterRequest(String userid, String password) {
    }

    record LoginResponse(boolean success, String message, UserInfo user) {
    }

    record UserInfo(String userid) {
    }

    record RegisterResponse(boolean success, String message) {
    }

    // Journal 관련 DTOs
    record JournalEntry(Long id, String userid, Long fileid, String fileurl, String filename, LocalDateTime createdAt,
            LocalDateTime updatedAt) {
    }

    record JournalSaveRequest(String filename, String content, String userid) {
    }

    record JournalSaveResponse(boolean success, String message, Long journalId, Long fileid, String fileurl) {
    }

    @PostMapping("/api/register")
    @ResponseBody
    public ResponseEntity<RegisterResponse> register(@RequestBody RegisterRequest request) {
        System.out.println("회원가입 시도 - userid: " + request.userid());

        // 입력 검증
        if (request.userid() == null || request.userid().isEmpty()) {
            System.out.println("회원가입 실패: userid가 비어있음");
            return ResponseEntity.badRequest().body(new RegisterResponse(false, "사용자 ID를 입력해주세요."));
        }
        if (request.password() == null || request.password().isEmpty()) {
            System.out.println("회원가입 실패: password가 비어있음");
            return ResponseEntity.badRequest().body(new RegisterResponse(false, "비밀번호를 입력해주세요."));
        }

        try {
            String sql = "INSERT INTO userinfo (userid, password) VALUES (?, ?)";
            jdbcTemplate.update(sql, request.userid(), request.password());

            System.out.println("회원가입 성공: " + request.userid());
            return ResponseEntity.ok(new RegisterResponse(true, "회원가입이 완료되었습니다."));
        } catch (DuplicateKeyException e) {
            // 중복 사용자 ID
            System.out.println("회원가입 실패: 중복 userid - " + request.userid());
            return ResponseEntity.badRequest().body(new RegisterResponse(false, "이미 존재하는 사용자 ID입니다."));
        } catch (Exception e) {
            System.err.println("회원가입 처리 중 오류: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(new RegisterResponse(false, "회원가입 중 오류가 발생했습니다."));
        }
    }

    // 헬퍼 메서드
    private ResponseEntity<LoginResponse> unauthorizedResponse(String message) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(new LoginResponse(false, message, null));
    }

    // LoginView와 호환되는 로그인 API
    @PostMapping("/api/login")
    @ResponseBody
    public ResponseEntity<?> login(@RequestBody Map<String, String> request) {
        String userid = request.get("s_userid");
        String userpass = request.get("s_userpass");

        System.out.println("로그인 시도 - userid: " + userid);

        // 입력값 검증
        if (userid == null || userid.isEmpty()) {
            System.out.println("로그인 실패: userid가 비어있음");
            return ResponseEntity.ok("NOT");
        }

        if (userpass == null || userpass.isEmpty()) {
            System.out.println("로그인 실패: password가 비어있음");
            return ResponseEntity.ok("NOT");
        }

        // DB에서 사용자 정보 조회
        String sql = "SELECT password FROM userinfo WHERE userid = ?";

        try {
            String storedPassword = jdbcTemplate.queryForObject(sql, String.class, userid);
            System.out.println("DB에서 사용자 찾음: " + userid);

            if (storedPassword.equals(userpass)) {
                // 로그인 성공
                System.out.println("로그인 성공: " + userid);
                Map<String, String> response = new ConcurrentHashMap<>();
                response.put("empnam", userid); // 사용자명을 userid로 설정
                response.put("userid", userid);
                return ResponseEntity.ok(response);
            } else {
                // 비밀번호 불일치
                System.out.println("로그인 실패: 비밀번호 불일치 - " + userid);
                return ResponseEntity.ok("NOT");
            }
        } catch (EmptyResultDataAccessException e) {
            // 사용자가 존재하지 않음
            System.out.println("로그인 실패: 사용자 없음 - " + userid);
            return ResponseEntity.ok("NOT");
        } catch (Exception e) {
            System.err.println("로그인 처리 중 오류: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.ok("NOT");
        }
    }

    // Journal 기반 매매일지 저장 API
    @PostMapping("/api/journal/save")
    @ResponseBody
    public ResponseEntity<JournalSaveResponse> saveJournal(@RequestBody JournalSaveRequest request) {
        System.out.println("매매일지 저장 시도 - userid: " + request.userid() + ", filename: " + request.filename());

        // 입력 검증
        if (request.userid() == null || request.userid().isEmpty()) {
            return ResponseEntity.badRequest().body(
                    new JournalSaveResponse(false, "사용자 ID가 필요합니다.", null, null, null));
        }
        if (request.filename() == null || request.filename().isEmpty()) {
            return ResponseEntity.badRequest().body(
                    new JournalSaveResponse(false, "파일명이 필요합니다.", null, null, null));
        }
        if (request.content() == null) {
            return ResponseEntity.badRequest().body(
                    new JournalSaveResponse(false, "내용이 필요합니다.", null, null, null));
        }

        try {
            // 1. 새로운 파일 ID 생성
            long newFileId = idCounter.incrementAndGet();

            // 2. 실제 마크다운 파일 저장 (uploads/md 폴더)
            Path filePath = Paths.get(UPLOAD_DIR, newFileId + ".md");
            Files.write(filePath, request.content().getBytes());
            System.out.println("마크다운 파일 저장 완료: " + filePath);

            // 3. 파일 URL 생성
            String fileUrl = "/md-files/" + newFileId + ".md";

            // 4. journal 테이블에 저장
            String insertJournalSql = """
                        INSERT INTO journal (userid, fileid, fileurl, filename)
                        VALUES (?, ?, ?, ?)
                    """;

            // KeyHolder를 사용하여 생성된 journal ID 가져오기
            var keyHolder = new org.springframework.jdbc.support.GeneratedKeyHolder();

            jdbcTemplate.update(connection -> {
                var ps = connection.prepareStatement(insertJournalSql, new String[] { "id" });
                ps.setString(1, request.userid());
                ps.setLong(2, newFileId);
                ps.setString(3, fileUrl);
                ps.setString(4, request.filename());
                return ps;
            }, keyHolder);

            Long journalId = keyHolder.getKey().longValue();
            System.out.println("Journal 저장 완료 - ID: " + journalId + ", FileID: " + newFileId);

            return ResponseEntity.ok(new JournalSaveResponse(true, "매매일지가 성공적으로 저장되었습니다.",
                    journalId, newFileId, fileUrl));

        } catch (Exception e) {
            System.err.println("매매일지 저장 중 오류: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(new JournalSaveResponse(false, "저장 중 오류가 발생했습니다: " + e.getMessage(),
                            null, null, null));
        }
    }

    // 사용자별 매매일지 목록 조회
    @GetMapping("/api/journal/list")
    @ResponseBody
    public ResponseEntity<List<JournalEntry>> getJournalList(@RequestParam String userid) {
        System.out.println("매매일지 목록 조회 - userid: " + userid);

        try {
            String sql = """
                        SELECT id, userid, fileid, fileurl, filename, created_at, updated_at
                        FROM journal
                        WHERE userid = ?
                        ORDER BY updated_at DESC
                    """;

            List<JournalEntry> journals = jdbcTemplate.query(sql,
                    (rs, rowNum) -> new JournalEntry(
                            rs.getLong("id"),
                            rs.getString("userid"),
                            rs.getLong("fileid"),
                            rs.getString("fileurl"),
                            rs.getString("filename"),
                            rs.getTimestamp("created_at").toLocalDateTime(),
                            rs.getTimestamp("updated_at").toLocalDateTime()),
                    userid);

            System.out.println("조회된 매매일지 수: " + journals.size());
            return ResponseEntity.ok(journals);

        } catch (Exception e) {
            System.err.println("매매일지 목록 조회 중 오류: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(new ArrayList<>());
        }
    }

    // 매매일지 내용 조회
    @GetMapping("/api/journal/content/{fileid}")
    @ResponseBody
    public ResponseEntity<FileContent> getJournalContent(@PathVariable Long fileid) {
        System.out.println("매매일지 내용 조회 - fileid: " + fileid);

        try {
            // journal 테이블에서 파일 정보 확인
            String checkSql = "SELECT COUNT(*) FROM journal WHERE fileid = ?";
            Integer count = jdbcTemplate.queryForObject(checkSql, Integer.class, fileid);

            if (count == 0) {
                return ResponseEntity.notFound().build();
            }

            // 실제 파일에서 내용 읽기
            Path filePath = Paths.get(UPLOAD_DIR, fileid + ".md");
            if (!Files.exists(filePath)) {
                return ResponseEntity.notFound().build();
            }

            String content = new String(Files.readAllBytes(filePath));
            System.out.println("매매일지 내용 조회 성공 - 길이: " + content.length());

            return ResponseEntity.ok(new FileContent(content));

        } catch (Exception e) {
            System.err.println("매매일지 내용 조회 중 오류: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    // 매매일지 업데이트
    @PutMapping("/api/journal/update/{fileid}")
    @ResponseBody
    public ResponseEntity<JournalSaveResponse> updateJournal(@PathVariable Long fileid,
            @RequestBody Map<String, String> request) {
        System.out.println("매매일지 업데이트 - fileid: " + fileid);

        String content = request.get("content");
        String filename = request.get("filename");

        try {

            // 파일 내용 업데이트
            Path filePath = Paths.get(UPLOAD_DIR, fileid + ".md");
            Files.write(filePath, content.getBytes());
            System.out.println("파일 내용 업데이트 완료: " + filePath);

            // journal 테이블 업데이트 (filename이 제공된 경우)
            if (filename != null) {
                String updateSql = "UPDATE journal SET filename = ?, updated_at = CURRENT_TIMESTAMP WHERE fileid = ?";
                jdbcTemplate.update(updateSql, filename, fileid);
                System.out.println("Journal 파일명 업데이트 완료");
            } else {
                String updateSql = "UPDATE journal SET updated_at = CURRENT_TIMESTAMP WHERE fileid = ?";
                jdbcTemplate.update(updateSql, fileid);
            }

            return ResponseEntity.ok(new JournalSaveResponse(true, "매매일지가 성공적으로 업데이트되었습니다.",
                    null, fileid, "/md-files/" + fileid + ".md"));

        } catch (Exception e) {
            System.err.println("매매일지 업데이트 중 오류: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(new JournalSaveResponse(false, "업데이트 중 오류가 발생했습니다: " + e.getMessage(),
                            null, null, null));
        }
    }

    // 매매일지 삭제
    @DeleteMapping("/api/journal/delete/{fileid}")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> deleteJournal(@PathVariable Long fileid) {
        System.out.println("매매일지 삭제 - fileid: " + fileid);

        try {
            // journal 테이블에서 삭제
            String deleteSql = "DELETE FROM journal WHERE fileid = ?";
            int deletedRows = jdbcTemplate.update(deleteSql, fileid);

            if (deletedRows == 0) {
                return ResponseEntity.notFound().build();
            }

            // 실제 파일 삭제
            Path filePath = Paths.get(UPLOAD_DIR, fileid + ".md");
            Files.deleteIfExists(filePath);
            System.out.println("파일 삭제 완료: " + filePath);

            return ResponseEntity.ok(Map.of(
                    "success", true,
                    "message", "매매일지가 성공적으로 삭제되었습니다."));

        } catch (Exception e) {
            System.err.println("매매일지 삭제 중 오류: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of(
                            "success", false,
                            "message", "삭제 중 오류가 발생했습니다: " + e.getMessage()));
        }
    }

    @RequestMapping(value = PATH)
    public String error() {
        return "forward:/index.html";
    }
}
